package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.JobStatus;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeTransport;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.ReconciliationAttemptRow;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import com.kholodilin.repogrowth.collection.util.WaitVsStallPolicy;
import com.kholodilin.repogrowth.collection.util.WaitVsStallPolicy.Verdict;
import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Reconciles one in-flight collector attempt against node status and recovery policy. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(
    name = {
      "rgm.orchestration.enabled",
      "rgm.credentials.enabled",
      "rgm.orchestration.recovery.enabled"
    },
    havingValue = "true")
public final class CollectorAttemptReconciler {
  private final CollectorNodeTransport client;
  private final CollectorNodeMonitorJdbcRepository nodesDb;
  private final CollectorResultIngestion ingestion;
  private final RecoverySettings policy;
  private final OrchestrationSettings nodes;
  private final AssignmentRecovery recovery;

  void reconcile(
      ReconciliationAttemptRow attempt,
      Instant now,
      Predicate<String> eligible,
      Consumer<JobStatus> remember) {
    UUID id = attempt.publicId(), job = attempt.jobId();
    String node = attempt.nodeKey(), endpoint = attempt.endpoint();
    boolean terminalKnown =
        OrchestrationStates.TERMINAL_COLLECTOR.contains(
            Objects.toString(attempt.lastCollectorState(), ""));
    Outcome outcome =
        probe(attempt, id, job, node, endpoint, now, terminalKnown, eligible, remember);
    if (!outcome.failed()) {
      return;
    }
    recover(attempt, id, job, node, outcome.terminalKnown(), eligible);
  }

  private record Outcome(boolean failed, boolean terminalKnown) {}

  private Outcome probe(
      ReconciliationAttemptRow attempt,
      UUID id,
      UUID job,
      String node,
      String endpoint,
      Instant now,
      boolean terminalKnown,
      Predicate<String> eligible,
      Consumer<JobStatus> remember) {
    if (!eligible.test(node)) {
      return new Outcome(true, terminalKnown);
    }
    if (!posted(attempt)) {
      // Still in the sender queue. A missing collector job is not a lost ACK.
      if (!attempt.deadlineAt().isAfter(now)) {
        return new Outcome(true, terminalKnown);
      }
      return new Outcome(false, terminalKnown);
    }
    try {
      var observed = client.status(node, endpoint, attempt.collectorJobId(), id);
      if (observed.isEmpty()) {
        // In-memory collectors drop jobs on restart. A remembered SUCCEEDED/FAILED/
        // RESULT_UNAVAILABLE must not block same-node reassignment once the job is gone.
        return new Outcome(true, false);
      }
      return handlePresent(
          attempt, id, job, node, endpoint, now, terminalKnown, observed.get(), remember);
    } catch (RuntimeException error) {
      return new Outcome(true, terminalKnown);
    }
  }

  private Outcome handlePresent(
      ReconciliationAttemptRow attempt,
      UUID id,
      UUID job,
      String node,
      String endpoint,
      Instant now,
      boolean terminalKnown,
      JobStatus status,
      Consumer<JobStatus> remember) {
    if (!status.jobId().equals(job) || !status.attemptId().equals(id))
      throw new IllegalStateException("Node status identity mismatch");
    remember.accept(status);
    if (!attempt.deadlineAt().isAfter(now)) {
      // A callback that arrives after the attempt deadline is not applied.
      return new Outcome(true, terminalKnown);
    }
    if (status.status() == JobState.SUCCEEDED
        || status.status() == JobState.FAILED
        || status.status() == JobState.CANCELLED) {
      return applyTerminalOutcome(id, job, node, endpoint, status);
    }
    return classifyLive(attempt, status, now, terminalKnown);
  }

  private static boolean posted(ReconciliationAttemptRow attempt) {
    return "ACKED".equals(attempt.dispatchState());
  }

  private Outcome applyTerminalOutcome(
      UUID id, UUID job, String node, String endpoint, JobStatus status) {
    // Persist terminalKnown before result recovery so apply/confirm failures never re-queue.
    try {
      applyTerminal(id, job, node, endpoint, status);
      return new Outcome(false, true);
    } catch (RuntimeException error) {
      return new Outcome(true, true);
    }
  }

  private Outcome classifyLive(
      ReconciliationAttemptRow attempt, JobStatus status, Instant now, boolean terminalKnown) {
    // Prefer WaitVsStallPolicy: future nextEligible (when present on wire) is HEALTHY_WAIT;
    // lease held with fresh progress is HEALTHY_RUNNING; otherwise STALLED (TZ §8 / IT08).
    Instant nextEligible = retryEligibleAt(status);
    Verdict verdict =
        WaitVsStallPolicy.classify(
            now, status.updatedAt(), nextEligible, attempt.deadlineAt(), policy.stalledAfter());
    if (verdict == Verdict.HEALTHY_WAIT || verdict == Verdict.HEALTHY_RUNNING) {
      return new Outcome(false, terminalKnown);
    }
    return new Outcome(true, terminalKnown);
  }

  private static Instant retryEligibleAt(JobStatus status) {
    if (status.status() != JobState.RETRY || status.failure() == null) {
      return null;
    }
    return status.failure().retryAt();
  }

  private void applyTerminal(UUID id, UUID job, String node, String endpoint, JobStatus status) {
    var receipt = nodesDb.resultReceipts(id);
    if (!receipt.isEmpty()) {
      client.confirm(node, endpoint, status.collectorJobId(), receipt.getFirst());
      return;
    }
    var result = client.result(node, endpoint, status.collectorJobId());
    if (result.isPresent()) {
      requireResultIdentity(result.get(), status, job, id);
      ingestion.apply(node, result.get());
      client.confirm(node, endpoint, status.collectorJobId(), result.get().eventId());
    } else if (status.status() == JobState.CANCELLED) {
      nodesDb.markCancelledLost(id);
    } else {
      nodesDb.markResultUnavailable(id);
    }
    // Never recollect a known terminal result because callback recovery failed.
  }

  private static void requireResultIdentity(
      ResultDelivery result, JobStatus status, UUID job, UUID id) {
    if (!result.collectorJobId().equals(status.collectorJobId())
        || !result.jobId().equals(job)
        || !result.attemptId().equals(id))
      throw new IllegalStateException("Node result identity mismatch");
  }

  private void recover(
      ReconciliationAttemptRow attempt,
      UUID id,
      UUID job,
      String node,
      boolean terminalKnown,
      Predicate<String> eligible) {
    if (terminalKnown) {
      nodesDb.markCheckedUnavailable(id);
      return;
    }
    nodesDb.incrementStatusFailures(id);
    int failures = nodesDb.statusFailures(id);
    var health = nodesDb.consecutiveFailures(node);
    boolean confirmed =
        failures >= policy.failureThreshold()
            && (eligible.test(node)
                || (!health.isEmpty() && health.getFirst() >= policy.failureThreshold()));
    if (!confirmed) return;
    reassign(attempt, job, id, node, eligible);
  }

  private void reassign(
      ReconciliationAttemptRow attempt,
      UUID job,
      UUID id,
      String node,
      Predicate<String> eligible) {
    var other =
        nodes.nodes().stream()
            .filter(n ->
                n.enabled()
                    && n.pool().equals(attempt.pool())
                    && !n.key().equals(node)
                    && eligible.test(n.key()))
            .sorted(Comparator.comparing(OrchestrationSettings.Node::key))
            .findFirst();
    // Single-node pools (mock stack): re-dispatch to the same collector after in-memory queue loss.
    // A sole node that is currently down is still the target, so the attempt is queued until it
    // accepts again instead of staying assigned with nowhere to go.
    var target =
        other.or(() ->
            nodes.nodes().stream()
                .filter(n -> n.enabled() && n.pool().equals(attempt.pool()) && n.key().equals(node))
                .findFirst());
    target.ifPresent(n -> recovery.reassign(job, id, n.key()));
  }
}
