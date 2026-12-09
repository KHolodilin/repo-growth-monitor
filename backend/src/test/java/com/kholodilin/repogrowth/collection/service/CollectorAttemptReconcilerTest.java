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
import com.kholodilin.repogrowth.collection.integration.CollectorNodeClient;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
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
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final int FAILURE_THRESHOLD = 3;

  private CollectorNodeClient client;
  private CollectorNodeMonitorJdbcRepository nodesDb;
  private CollectorResultIngestion ingestion;
  private AssignmentRecovery recovery;
  private RecoverySettings policy;
  private OrchestrationSettings nodes;
  private UUID attemptId;
  private UUID jobId;
  private UUID collectorJobId;
  private Map<String, Object> attempt;
  private AtomicReference<JobStatus> remembered;

  @BeforeEach
  void setUp() {
    client = mock(CollectorNodeClient.class);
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
    attempt = new HashMap<>();
    attempt.put("public_id", attemptId);
    attempt.put("job_id", jobId);
    attempt.put("node_key", "node-a");
    attempt.put("endpoint", "http://collector-a");
    attempt.put("collector_job_id", collectorJobId);
    attempt.put("pool", "default");
    attempt.put("deadline_at", NOW.plusSeconds(3600));
    attempt.put("last_collector_state", "RUNNING");
    remembered = new AtomicReference<>();
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD - 1, FAILURE_THRESHOLD);
    when(nodesDb.consecutiveFailures("node-a")).thenReturn(List.of(FAILURE_THRESHOLD));
    when(nodesDb.resultReceipts(attemptId)).thenReturn(List.of());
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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

    verify(nodesDb).markResultUnavailable(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
    verify(nodesDb, never()).markCheckedUnavailable(attemptId);
  }

  @Test
  void stalledRunningJobEscalatesAfterFailureThreshold() {
    attempt.put("deadline_at", NOW.plus(Duration.ofHours(1)));
    attempt.put("last_collector_state", "RUNNING");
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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

    verify(recovery).reassign(jobId, attemptId, "node-b");
  }

  @Test
  void missingJobAfterRestartClearsTerminalAndMayReassign() {
    attempt.put("last_collector_state", "SUCCEEDED");
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.empty());

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

    verify(nodesDb, never()).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery, never()).reassign(any(), any(), anyString());
  }

  @Test
  void ineligibleNodeIncrementsFailuresAndMayReassign() {
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        "node-b"::equals,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

    verify(client, never()).status(anyString(), anyString(), any(), any());
    verify(nodesDb).incrementStatusFailures(attemptId);
    verify(recovery).reassign(jobId, attemptId, "node-b");
  }

  @Test
  void statusProbeExceptionTreatsAttemptAsFailed() {
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenThrow(new IllegalStateException("node down"));
    when(nodesDb.statusFailures(attemptId)).thenReturn(1);

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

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

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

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
    when(nodesDb.statusFailures(attemptId)).thenReturn(FAILURE_THRESHOLD);
    when(client.status(eq("node-a"), eq("http://collector-a"), eq(collectorJobId), eq(attemptId)))
        .thenReturn(Optional.empty());

    CollectorAttemptReconciler.reconcile(
        attempt,
        NOW,
        key -> true,
        client,
        nodesDb,
        ingestion,
        policy,
        nodes,
        recovery,
        remembered::set);

    verify(recovery).reassign(jobId, attemptId, "node-a");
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
}
