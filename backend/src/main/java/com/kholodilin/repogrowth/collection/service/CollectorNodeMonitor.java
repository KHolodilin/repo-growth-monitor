package com.kholodilin.repogrowth.collection.service;


import com.kholodilin.collector.contracts.CollectorProtocol.JobStatus;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeClient;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@ConditionalOnProperty(
    name = {
      "rgm.orchestration.enabled",
      "rgm.credentials.enabled",
      "rgm.orchestration.recovery.enabled"
    },
    havingValue = "true")
public class CollectorNodeMonitor {
  private final CollectorMonitorDependencies deps;
  private final TransactionTemplate tx;
  private final AssignmentRecovery recovery;
  private final CollectorResultIngestion ingestion;
  private final Clock clock;
  private final String owner = "monitor-" + UUID.randomUUID();

  public CollectorNodeMonitor(
      CollectorMonitorDependencies deps,
      TransactionTemplate tx,
      AssignmentRecovery recovery,
      CollectorResultIngestion ingestion,
      Clock clock) {
    this.deps = deps;
    this.tx = tx;
    this.recovery = recovery;
    this.ingestion = ingestion;
    this.clock = clock;
  }

  public boolean eligible(String node) {
    return deps.nodesDb().isEligible(node, deps.policy().nodeInterval().multipliedBy(3).toMillis());
  }

  @Scheduled(fixedDelayString = "${rgm.orchestration.recovery.tick-interval:1000}")
  public void tick() {
    if (TransactionSynchronizationManager.isActualTransactionActive())
      throw new IllegalStateException("Node HTTP cannot run in a product transaction");
    for (var node : deps.nodes().nodes()) if (node.enabled()) probe(node);
    var attempts = deps.nodesDb().attemptsDue(deps.policy().nodeInterval().toMillis(), deps.policy().batchSize());
    for (var attempt : attempts) reconcile(attempt);
  }

  private void probe(OrchestrationSettings.Node node) {
    Long generation =
        tx.execute(status -> {
          deps.nodesDb().ensureHealthRow(node.key());
          var rows = deps.nodesDb().claimHealthCheck(node.key());
          if (rows.isEmpty()) return null;
          long next = rows.getFirst() + 1;
          deps.nodesDb().lockHealthCheck(
              next,
              owner,
              deps.nodes().connectTimeout().plus(deps.nodes().readTimeout()).plusSeconds(10).toMillis(),
              node.key());
          return next;
        });
    if (generation == null) return;
    boolean up;
    try {
      up = deps.client().ready(node.key(), OrchestrationSettings.endpoint(node));
    } catch (RuntimeException error) {
      up = false;
    }
    deps.nodesDb().recordHealthResult(up, deps.policy().nodeInterval().toMillis(), node.key(), owner, generation);
  }

  private void reconcile(Map<String, Object> attempt) {
    CollectorAttemptReconciler.reconcile(
        attempt,
        clock.instant(),
        this::eligible,
        deps.client(),
        deps.nodesDb(),
        ingestion,
        deps.policy(),
        deps.nodes(),
        recovery,
        this::remember);
  }

  private void remember(JobStatus status) {
    tx.executeWithoutResult(transaction -> {
      deps.nodesDb().lockRequestByJob(status.jobId());
      var tasks = deps.nodesDb().lockTask(status.jobId());
      if (tasks.isEmpty() || !status.attemptId().equals(tasks.getFirst().get("current_attempt_id")))
        return;
      var ids = deps.nodesDb().lockAttemptCollectorJob(status.attemptId());
      if (ids.isEmpty()
          || (ids.getFirst() != null && !ids.getFirst().equals(status.collectorJobId())))
        throw new IllegalStateException("Collector job identity changed");
      Instant now = clock.instant();
      Instant progress = status.updatedAt().isAfter(now) ? now : status.updatedAt();
      deps.nodesDb().rememberProgress(
          status.collectorJobId(), progress, status.status().name(), status.attemptId());
      deps.nodesDb().acceptReadyTask(status.jobId());
      deps.nodesDb().ackDispatch(status.attemptId());
    });
  }
}
