package com.kholodilin.repogrowth.collection.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.JobStatus;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeTransport;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.ReconciliationAttemptRow;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class CollectorAttemptReconcilerTest {
  private CollectorAttemptReconciler reconciler;
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final int FAILURE_THRESHOLD = 3;

  private CollectorNodeTransport client;
  private CollectorNodeMonitorJdbcRepository nodesDb;
  private CollectorResultIngestion ingestion;
  private AssignmentRecovery recovery;
  private RecoverySettings policy;
  private OrchestrationSettings nodes;
  private UUID attemptId;
  private UUID jobId;
  private UUID collectorJobId;
  private ReconciliationAttemptRow attempt;
  private AtomicReference<JobStatus> remembered;

  @BeforeEach
  void setUp() {
    client = mock(CollectorNodeTransport.class);
    nodesDb = mock(CollectorNodeMonitorJdbcRepository.class);
    ingestion = mock(CollectorResultIngestion.class);
    recovery = mock(AssignmentRecovery.class);
    policy =
        new RecoverySettings(
            true,
            Duration.ofMinutes(1),
            Duration.ofSeconds(30),
            Duration.ofMinutes(2),
            FAILURE_THRESHOLD,
            10,
            5);
    nodes =
        new OrchestrationSettings(
            true,
            "default",
            "rgm-results",
            Duration.ofHours(1),
            Duration.ofSeconds(30),
            Duration.ofSeconds(5),
            Duration.ofSeconds(2),
            Duration.ofSeconds(5),
            true,
            List.of(
                new OrchestrationSettings.Node(
                    "node-a",
                    "default",
                    URI.create("http://collector-a"),
                    true,
                    "service-token-01234567890123456789"),
                new OrchestrationSettings.Node(
                    "node-b",
                    "default",
                    URI.create("http://collector-b"),
                    true,
                    "service-token-01234567890123456789")),
            List.of());
    attemptId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    jobId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    collectorJobId = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    attempt = reconciliationRow(NOW.plusSeconds(3600), "RUNNING");
    remembered = new AtomicReference<>();
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD - 1, FAILURE_THRESHOLD);
    when(nodesDb.consecutiveFailures("node-a")).thenReturn(List.of(FAILURE_THRESHOLD));
    when(nodesDb.resultReceipts(attemptId)).thenReturn(List.of());
    reconciler =
        new CollectorAttemptReconciler(client, nodesDb, ingestion, policy, nodes, recovery);
  }

  @ParameterizedTest
  @EnumSource(
      value = JobState.class,
      names = {"SUCCEEDED", "FAILED"})
  void terminalApplyFailureDoesNotReassign(JobState terminal) {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            terminal,
            NOW.minus(Duration.ofMinutes(5)),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    ResultDelivery delivery = delivery(terminal);
    when(client.result(eq("node-a"), eq("http://collector-a"), eq(collectorJobId)))
        .thenReturn(Optional.of(delivery));
    doThrow(new IllegalStateException("apply boom"))
        .when(ingestion)
        .apply(eq("node-a"), eq(delivery));

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    assertThat(remembered.get()).isEqualTo(status);
    verify(nodesDb).markCheckedUnavailable(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
    verify(nodesDb, never()).incrementStatusFailures(attemptId);
  }

  @Test
  void happyPathRecoversSucceededResultWithoutReassignment() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.SUCCEEDED,
            NOW.minusSeconds(10),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    ResultDelivery delivery = delivery(JobState.SUCCEEDED);
    when(client.result(eq("node-a"), eq("http://collector-a"), eq(collectorJobId)))
        .thenReturn(Optional.of(delivery));
    when(ingestion.apply(eq("node-a"), eq(delivery)))
        .thenReturn(new CollectorResultIngestion.Applied(delivery.eventId(), "APPLIED"));

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(ingestion).apply("node-a", delivery);
    verify(client).confirm("node-a", "http://collector-a", collectorJobId, delivery.eventId());
    verify(recovery, never()).reassign(any(), any(), anyString());
    verify(nodesDb, never()).markCheckedUnavailable(attemptId);
    verify(nodesDb, never()).incrementStatusFailures(attemptId);
  }

  @Test
  void terminalWithStoredReceiptConfirmsWithoutFetchingResult() {
    UUID receipt = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.SUCCEEDED,
            NOW.minusSeconds(10),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.resultReceipts(attemptId)).thenReturn(List.of(receipt));

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(client).confirm("node-a", "http://collector-a", collectorJobId, receipt);
    verify(client, never()).result(anyString(), anyString(), any());
    verify(ingestion, never()).apply(anyString(), any());
  }

  @Test
  void terminalWithoutResultMarksUnavailableInsteadOfReassigning() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.SUCCEEDED,
            NOW.minusSeconds(10),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(client.result(eq("node-a"), eq("http://collector-a"), eq(collectorJobId)))
        .thenReturn(Optional.empty());

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).markResultUnavailable(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
    verify(nodesDb, never()).markCheckedUnavailable(attemptId);
  }

  @Test
  void lostCancelCallbackIsCancelledInsteadOfUnavailable() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.CANCELLED,
            NOW.minusSeconds(10),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(client.result(eq("node-a"), eq("http://collector-a"), eq(collectorJobId)))
        .thenReturn(Optional.empty());

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).markCancelledLost(attemptId);
    verify(nodesDb, never()).markResultUnavailable(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
    verify(ingestion, never()).apply(anyString(), any());
  }

  @Test
  void stalledRunningJobEscalatesAfterFailureThreshold() {
    attempt = reconciliationRow(NOW.plus(Duration.ofHours(1)), "RUNNING");
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.RUNNING,
            NOW.minus(Duration.ofMinutes(5)),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(recovery).reassign(jobId, attemptId, "node-b");
  }

  @Test
  void missingJobAfterRestartClearsTerminalAndMayReassign() {
    attempt = reconciliationRow(NOW.plusSeconds(3600), "SUCCEEDED");
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.empty());

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(recovery).reassign(jobId, attemptId, "node-b");
    verify(nodesDb, never()).markCheckedUnavailable(attemptId);
  }

  @Test
  void existingReceiptConfirmsWithoutFetchingResult() {
    UUID receipt = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.SUCCEEDED,
            NOW.minusSeconds(5),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.resultReceipts(attemptId)).thenReturn(List.of(receipt));

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(client).confirm("node-a", "http://collector-a", collectorJobId, receipt);
    verify(client, never()).result(anyString(), anyString(), any());
    verify(ingestion, never()).apply(anyString(), any());
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void missingResultMarksUnavailableWithoutReassignment() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.FAILED,
            NOW.minusSeconds(5),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(client.result(eq("node-a"), eq("http://collector-a"), eq(collectorJobId)))
        .thenReturn(Optional.empty());

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).markResultUnavailable(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void acceptedWithinStalledWindowDoesNotRecover() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.ACCEPTED,
            NOW.minusSeconds(30),
            null,
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb, never()).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void stalledAcceptedBeyondStalledAfterEscalates() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.ACCEPTED,
            NOW.minus(Duration.ofMinutes(5)),
            null,
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery).reassign(jobId, attemptId, "node-b");
  }

  @Test
  void stalledRunningAttemptIncrementsFailuresWithoutImmediateReassign() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.RUNNING,
            NOW.minus(Duration.ofMinutes(10)),
            null,
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.statusFailures(attemptId)).thenReturn(1);

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void ineligibleNodeIncrementsFailuresAndMayReassign() {
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);

    reconciler.reconcile(attempt, NOW, "node-b"::equals, remembered::set);

    verify(client, never()).status(anyString(), anyString(), any(), any());
    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery).reassign(jobId, attemptId, "node-b");
  }

  @Test
  void statusProbeExceptionTreatsAttemptAsFailed() {
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenThrow(new IllegalStateException("node down"));
    when(nodesDb.statusFailures(attemptId)).thenReturn(1);

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void resultIdentityMismatchMarksTerminalKnownWithoutReassignment() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.SUCCEEDED,
            NOW.minusSeconds(5),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    ResultDelivery mismatched =
        new ResultDelivery(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            jobId,
            attemptId,
            TaskType.STATS,
            "202",
            JobState.SUCCEEDED,
            Snapshot.of(NOW, true, Map.of(), null, List.of(), List.of(), List.of(), null, null),
            null);
    when(client.result(eq("node-a"), eq("http://collector-a"), eq(collectorJobId)))
        .thenReturn(Optional.of(mismatched));

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).markCheckedUnavailable(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void singleNodePoolReassignsToSameNodeAfterLoss() {
    nodes =
        new OrchestrationSettings(
            true,
            "default",
            "rgm-results",
            Duration.ofHours(1),
            Duration.ofSeconds(30),
            Duration.ofSeconds(5),
            Duration.ofSeconds(2),
            Duration.ofSeconds(5),
            true,
            List.of(
                new OrchestrationSettings.Node(
                    "node-a",
                    "default",
                    URI.create("http://collector-a"),
                    true,
                    "service-token-01234567890123456789")),
            List.of());
    reconciler =
        new CollectorAttemptReconciler(client, nodesDb, ingestion, policy, nodes, recovery);
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.empty());

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(recovery).reassign(jobId, attemptId, "node-a");
  }

  @Test
  void statusIdentityMismatchIsTreatedAsProbeFailure() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            UUID.randomUUID(),
            attemptId,
            JobState.RUNNING,
            NOW.minusSeconds(5),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.statusFailures(attemptId)).thenReturn(1);

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void acceptedBeyondStalledAfterEscalates() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.ACCEPTED,
            NOW.minus(Duration.ofMinutes(5)),
            null,
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.statusFailures(attemptId)).thenReturn(1);

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void retryBeyondStalledAfterEscalates() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.RETRY,
            NOW.minus(Duration.ofMinutes(10)),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.statusFailures(attemptId)).thenReturn(1);

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
  }

  @Test
  void freshProgressDoesNotRecoverWhileDeadlineHolds() {
    JobStatus fresh =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.RUNNING,
            NOW.minusSeconds(10),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(fresh));
    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);
    verify(nodesDb, never()).incrementStatusFailures(attemptId);
  }

  @Test
  void acceptedWithFreshProgressDoesNotRecover() {
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.ACCEPTED,
            NOW.minusSeconds(30),
            null,
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb, never()).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void queuedAttemptBeforeTheFirstPostIsNotALostAck() {
    attempt =
        new ReconciliationAttemptRow(
            attemptId,
            jobId,
            null,
            "node-a",
            "default",
            "http://collector-a",
            NOW.plusSeconds(3600),
            null,
            "READY");

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(client, never()).status(anyString(), anyString(), any(), any());
    verify(nodesDb, never()).incrementStatusFailures(any());
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void ackedAttemptMissingFromTheCollectorIsALostAck() {
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.empty());
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);

    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
  }

  @Test
  void expiredDeadlineRecoversEvenWhenProgressIsFresh() {
    attempt = reconciliationRow(NOW.minusSeconds(1), "RUNNING");
    JobStatus status =
        new JobStatus(
            VERSION,
            collectorJobId,
            jobId,
            attemptId,
            JobState.RUNNING,
            NOW.minusSeconds(5),
            UUID.randomUUID(),
            null);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.of(status));
    when(nodesDb.statusFailures(attemptId)).thenReturn(1);
    reconciler.reconcile(attempt, NOW, key -> true, remembered::set);
    verify(nodesDb).incrementStatusFailures(attemptId);
  }

  @Test
  void confirmedFailureWithoutEligibleTargetDoesNotReassign() {
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);
    when(nodesDb.consecutiveFailures("node-a")).thenReturn(List.of());
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenThrow(new IllegalStateException("down"));

    reconciler.reconcile(attempt, NOW, key -> false, remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void soleConfiguredNodeIsRequeuedWhenItIsUnhealthy() {
    OrchestrationSettings only =
        new OrchestrationSettings(
            true,
            "default",
            "rgm-results",
            Duration.ofHours(1),
            Duration.ofSeconds(30),
            Duration.ofSeconds(5),
            Duration.ofSeconds(2),
            Duration.ofSeconds(5),
            true,
            List.of(
                new OrchestrationSettings.Node(
                    "node-a",
                    "default",
                    URI.create("http://collector-a"),
                    true,
                    "service-token-01234567890123456789")),
            List.of());
    reconciler = new CollectorAttemptReconciler(client, nodesDb, ingestion, policy, only, recovery);
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);
    when(nodesDb.consecutiveFailures("node-a")).thenReturn(List.of(FAILURE_THRESHOLD));
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.empty());

    reconciler.reconcile(attempt, NOW, key -> false, remembered::set);

    verify(recovery).reassign(jobId, attemptId, "node-a");
  }

  @Test
  void healthThresholdConfirmsReassignmentWhenNodeIsIneligible() {
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);
    when(nodesDb.consecutiveFailures("node-a")).thenReturn(List.of(FAILURE_THRESHOLD));
    reconciler.reconcile(attempt, NOW, "node-b"::equals, remembered::set);
    verify(recovery).reassign(jobId, attemptId, "node-b");
  }

  private ResultDelivery delivery(JobState state) {
    if (state == JobState.FAILED) {
      return new ResultDelivery(
          VERSION,
          UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd"),
          UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee"),
          collectorJobId,
          jobId,
          attemptId,
          TaskType.STATS,
          "202",
          state,
          null,
          new com.kholodilin.collector.contracts.CollectorProtocol.Failure(
              com.kholodilin.collector.contracts.CollectorProtocol.ErrorCode.SOURCE_UNAVAILABLE,
              false,
              "failed",
              null));
    }
    return new ResultDelivery(
        VERSION,
        UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd"),
        UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee"),
        collectorJobId,
        jobId,
        attemptId,
        TaskType.STATS,
        "202",
        state,
        Snapshot.of(NOW, true, Map.of(), null, List.of(), List.of(), List.of(), null, null),
        null);
  }

  private ReconciliationAttemptRow reconciliationRow(Instant deadlineAt, String lastState) {
    return new ReconciliationAttemptRow(
        attemptId,
        jobId,
        collectorJobId,
        "node-a",
        "default",
        "http://collector-a",
        deadlineAt,
        lastState,
        "ACKED");
  }
}
