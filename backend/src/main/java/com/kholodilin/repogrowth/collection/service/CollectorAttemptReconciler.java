package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.JobStatus;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeClient;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Reconciles one in-flight collector attempt against node status and recovery policy. */
public final class CollectorAttemptReconciler {
  private CollectorAttemptReconciler() {}

  static void reconcile(
      Map<String, Object> attempt,
      Instant now,
      Predicate<String> eligible,
      CollectorNodeClient client,
      CollectorNodeMonitorJdbcRepository nodesDb,
      CollectorResultIngestion ingestion,
      RecoverySettings policy,
      OrchestrationSettings nodes,
      AssignmentRecovery recovery,
      Consumer<JobStatus> remember) {
    UUID id = (UUID) attempt.get("public_id"), job = (UUID) attempt.get("job_id");
    String node = (String) attempt.get("node_key"), endpoint = (String) attempt.get("endpoint");
    boolean terminalKnown =
        OrchestrationStates.TERMINAL_COLLECTOR.contains(
            Objects.toString(attempt.get("last_collector_state"), ""));
    Outcome outcome =
        probe(
            attempt,
            id,
            job,
            node,
            endpoint,
            now,
            terminalKnown,
            eligible,
            client,
            nodesDb,
            ingestion,
            policy,
            remember);
    if (!outcome.failed()) {
      return;
    }
    recover(
        attempt,
        id,
        job,
        node,
        outcome.terminalKnown(),
        eligible,
        nodesDb,
        policy,
        nodes,
        recovery);
  }

  private record Outcome(boolean failed, boolean terminalKnown) {}

  private static Outcome probe(
      Map<String, Object> attempt,
      UUID id,
      UUID job,
      String node,
      String endpoint,
      Instant now,
      boolean terminalKnown,
      Predicate<String> eligible,
      CollectorNodeClient client,
      CollectorNodeMonitorJdbcRepository nodesDb,
      CollectorResultIngestion ingestion,
      RecoverySettings policy,
      Consumer<JobStatus> remember) {
    if (!eligible.test(node)) {
      return new Outcome(true, terminalKnown);
    }
    try {
      var observed = client.status(node, endpoint, (UUID) attempt.get("collector_job_id"), id);
      if (observed.isEmpty()) {
        // In-memory collectors drop jobs on restart. A remembered SUCCEEDED/FAILED/
        // RESULT_UNAVAILABLE must not block same-node reassignment once the job is gone.
        return new Outcome(true, false);
      }
      return handlePresent(
          attempt,
          id,
          job,
          node,
          endpoint,
          now,
          terminalKnown,
          observed.get(),
          client,
          nodesDb,
          ingestion,
          policy,
          remember);
    } catch (RuntimeException error) {
      return new Outcome(true, terminalKnown);
    }
  }

  private static Outcome handlePresent(
      Map<String, Object> attempt,
      UUID id,
      UUID job,
      String node,
      String endpoint,
      Instant now,
      boolean terminalKnown,
      JobStatus status,
      CollectorNodeClient client,
      CollectorNodeMonitorJdbcRepository nodesDb,
      CollectorResultIngestion ingestion,
      RecoverySettings policy,
      Consumer<JobStatus> remember) {
    if (!status.jobId().equals(job) || !status.attemptId().equals(id))
      throw new IllegalStateException("Node status identity mismatch");
    remember.accept(status);
    if (status.status() == JobState.SUCCEEDED || status.status() == JobState.FAILED) {
      // Persist terminalKnown before result recovery so apply/confirm failures never re-queue.
      try {
        applyTerminal(id, job, node, endpoint, status, client, nodesDb, ingestion);
        return new Outcome(false, true);
      } catch (RuntimeException error) {
        return new Outcome(true, true);
      }
    }
    Instant progress = status.updatedAt();
    Instant deadline = (Instant) attempt.get("deadline_at");
    if (stillProgressing(status, progress, deadline, now, policy)) {
      return new Outcome(false, terminalKnown);
    }
    return new Outcome(true, terminalKnown);
  }

  private static boolean stillProgressing(
      JobStatus status, Instant progress, Instant deadline, Instant now, RecoverySettings policy) {
    return deadline.isAfter(now)
        && (status.status() == JobState.ACCEPTED
            || status.status() == JobState.RETRY
            || progress.plus(policy.stalledAfter()).isAfter(now));
  }

  private static void applyTerminal(
      UUID id,
      UUID job,
      String node,
      String endpoint,
      JobStatus status,
      CollectorNodeClient client,
      CollectorNodeMonitorJdbcRepository nodesDb,
      CollectorResultIngestion ingestion) {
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

  private static void recover(
      Map<String, Object> attempt,
      UUID id,
      UUID job,
      String node,
      boolean terminalKnown,
      Predicate<String> eligible,
      CollectorNodeMonitorJdbcRepository nodesDb,
      RecoverySettings policy,
      OrchestrationSettings nodes,
      AssignmentRecovery recovery) {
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
    reassign(attempt, job, id, node, eligible, nodes, recovery);
  }

  private static void reassign(
      Map<String, Object> attempt,
      UUID job,
      UUID id,
      String node,
      Predicate<String> eligible,
      OrchestrationSettings nodes,
      AssignmentRecovery recovery) {
    var other =
        nodes.nodes().stream()
            .filter(n ->
                n.enabled()
                    && n.pool().equals(attempt.get("pool"))
                    && !n.key().equals(node)
                    && eligible.test(n.key()))
            .sorted(Comparator.comparing(OrchestrationSettings.Node::key))
            .findFirst();
    // Single-node pools (mock stack): re-dispatch to the same collector after in-memory queue loss.
    var target =
        other.or(() ->
            nodes.nodes().stream()
                .filter(n -> n.enabled() && n.key().equals(node) && eligible.test(n.key()))
                .findFirst());
    target.ifPresent(n -> recovery.reassign(job, id, n.key()));
  }
}
