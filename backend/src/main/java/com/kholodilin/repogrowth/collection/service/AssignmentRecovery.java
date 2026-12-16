package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.RecoveryActiveTaskRow;
import com.kholodilin.repogrowth.collection.model.RecoveryAttemptDispatchRow;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.AssignmentRecoveryJdbcRepository;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * RGM-owned atomic reassignment. A network failure alone must never call this without policy
 * evaluation.
 */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class AssignmentRecovery {
  public record Reassigned(boolean changed, UUID jobId, UUID attemptId, String reason) {}

  private final AssignmentRecoveryJdbcRepository recovery;
  private final TransactionTemplate tx;
  private final OrchestrationSettings settings;
  private final RecoverySettings recoverySettings;
  private final JsonMapper json;
  private final LegacyCollectionRunFinalizer legacyRuns;
  private final CollectionCredentialGate credentialGate;

  public Reassigned reassign(UUID jobId, UUID expectedAttempt, String targetNode) {
    return tx.execute(status -> reassignLocked(jobId, expectedAttempt, targetNode));
  }

  private Reassigned reassignLocked(UUID jobId, UUID expectedAttempt, String targetNode) {
    recovery.lockRequestByJob(jobId);
    var tasks = recovery.lockActiveTask(jobId);
    Reassigned blocked = rejectInactiveTask(jobId, expectedAttempt, tasks);
    if (blocked != null) {
      return blocked;
    }
    var task = tasks.getFirst();
    RecoveryAttemptDispatchRow prior = recovery.lockAttemptDispatch(expectedAttempt);
    Instant now = recovery.clockTimestamp();
    blocked = rejectUnreadyAttempt(jobId, expectedAttempt, prior, now);
    if (blocked != null) {
      return blocked;
    }
    if (prior.attemptNo() >= recoverySettings.maximumAttempts()) {
      return failAtAttemptLimit(jobId, expectedAttempt, task);
    }
    var target = resolveTarget(targetNode, prior.pool());
    Long nodeId =
        recovery.upsertCollectorNode(
            target.key(), target.pool(), OrchestrationSettings.endpoint(target));
    JobRequest original = json.readValue(prior.payloadJson(), JobRequest.class);
    AuthorizationScope authorization = currentAuthorization(task, original);
    if (staleBinding(original, authorization)) {
      return failStaleBinding(jobId, expectedAttempt, task);
    }
    return persistReplacement(
        jobId, expectedAttempt, task, prior, now, nodeId, target, original, authorization);
  }

  private static Reassigned rejectInactiveTask(
      UUID jobId, UUID expectedAttempt, List<RecoveryActiveTaskRow> tasks) {
    if (tasks.isEmpty()) {
      return new Reassigned(false, jobId, expectedAttempt, OrchestrationStates.REASON_NOT_ACTIVE);
    }
    var task = tasks.getFirst();
    if (!expectedAttempt.equals(task.currentAttemptId())) {
      return new Reassigned(
          false, jobId, task.currentAttemptId(), OrchestrationStates.REASON_NOT_CURRENT);
    }
    if (!OrchestrationStates.OPEN_TASK.contains(task.state())) {
      return new Reassigned(false, jobId, expectedAttempt, OrchestrationStates.REASON_TERMINAL);
    }
    return null;
  }

  private Reassigned rejectUnreadyAttempt(
      UUID jobId, UUID expectedAttempt, RecoveryAttemptDispatchRow prior, Instant now) {
    if (!OrchestrationStates.ACTIVE_ATTEMPT.contains(prior.state())) {
      return new Reassigned(false, jobId, expectedAttempt, OrchestrationStates.REASON_NOT_ACTIVE);
    }
    if (prior.assignedAt().plus(recoverySettings.minimumAge()).isAfter(now)) {
      return new Reassigned(false, jobId, expectedAttempt, OrchestrationStates.REASON_TOO_RECENT);
    }
    return null;
  }

  private Reassigned failAtAttemptLimit(
      UUID jobId, UUID expectedAttempt, RecoveryActiveTaskRow task) {
    recovery.failAttempt(expectedAttempt);
    recovery.failTask(task.id());
    recovery.blockDispatch(expectedAttempt, OrchestrationStates.LAST_ERROR_ATTEMPT_LIMIT);
    recovery.failRequestIfIdle(task.requestId());
    // Orchestration ended without a collector result — still close the legacy banner row.
    legacyRuns.recordTaskFailure(
        task.id(),
        OrchestrationStates.REASON_ATTEMPT_LIMIT,
        OrchestrationStates.LAST_ERROR_ATTEMPT_LIMIT);
    return new Reassigned(false, jobId, expectedAttempt, OrchestrationStates.REASON_ATTEMPT_LIMIT);
  }

  private OrchestrationSettings.Node resolveTarget(String targetNode, String pool) {
    return settings.nodes().stream()
        .filter(n -> n.enabled() && n.key().equals(targetNode) && n.pool().equals(pool))
        .findFirst()
        .orElseThrow(() ->
            new IllegalArgumentException(
                "Reassignment requires an enabled configured node in the same pool"));
  }

  private static boolean staleBinding(JobRequest original, AuthorizationScope authorization) {
    return original.authorization() != null && authorization == null;
  }

  private Reassigned failStaleBinding(
      UUID jobId, UUID expectedAttempt, RecoveryActiveTaskRow task) {
    recovery.failAttempt(expectedAttempt);
    recovery.failTask(task.id());
    recovery.blockDispatch(expectedAttempt, "STALE_BINDING");
    recovery.failRequestIfIdle(task.requestId());
    return new Reassigned(false, jobId, expectedAttempt, "STALE_BINDING");
  }

  private Reassigned persistReplacement(
      UUID jobId,
      UUID expectedAttempt,
      RecoveryActiveTaskRow task,
      RecoveryAttemptDispatchRow prior,
      Instant now,
      Long nodeId,
      OrchestrationSettings.Node target,
      JobRequest original,
      AuthorizationScope authorization) {
    UUID next = UUID.randomUUID();
    Instant deadline =
        now.plus(settings.jobTimeout()).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    JobRequest replacement =
        new JobRequest(
            original.schemaVersion(),
            original.requestId(),
            original.jobId(),
            next,
            original.type(),
            original.repository(),
            original.businessDate(),
            original.configurationRevision(),
            original.parameters(),
            original.destinationRef(),
            deadline,
            authorization);
    writeCurrentAuthorization(task, original, authorization);
    recovery.supersedeAttempt(expectedAttempt, now);
    recovery.blockDispatchSuperseded(expectedAttempt, OrchestrationStates.LAST_ERROR_SUPERSEDED);
    recovery.insertAttempt(next, task.id(), prior.attemptNo() + 1, nodeId);
    recovery.setCurrentAttemptReady(next, task.id());
    recovery.insertDispatch(
        next,
        OrchestrationSettings.endpoint(target),
        json.writeValueAsString(replacement),
        deadline);
    return new Reassigned(true, jobId, next, OrchestrationStates.REASON_REASSIGNED);
  }

  private void writeCurrentAuthorization(
      RecoveryActiveTaskRow task, JobRequest original, AuthorizationScope authorization) {
    if (authorization == null) {
      return;
    }
    if (original.authorization() != null
        && authorization.context().equals(original.authorization().context())) {
      return;
    }
    recovery.setTaskAuthorization(
        UUID.fromString(authorization.context()), authorization.credentialRef(), task.id());
  }

  private AuthorizationScope currentAuthorization(RecoveryActiveTaskRow task, JobRequest original) {
    if (task.repositoryId() == null || !credentialGate.vaultAvailable()) {
      return original.authorization();
    }
    try {
      // scope() joins the current transaction and marks it rollback-only when the binding is
      // missing. A savepoint lets that failure stay a null scope instead of aborting reassignment.
      if (TransactionSynchronizationManager.isActualTransactionActive()
          && tx.getTransactionManager() != null) {
        TransactionTemplate nested = new TransactionTemplate(tx.getTransactionManager());
        nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        return nested.execute(status -> credentialGate.scope(task.repositoryId()));
      }
      return credentialGate.scope(task.repositoryId());
    } catch (RuntimeException unavailable) {
      return null;
    }
  }
}
