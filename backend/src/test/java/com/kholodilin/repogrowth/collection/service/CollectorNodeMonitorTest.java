package com.kholodilin.repogrowth.collection.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.JobStatus;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeTransport;
import com.kholodilin.repogrowth.collection.model.LockedTaskAttemptRef;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class CollectorNodeMonitorTest {
  @Test
  void eligibleTickAndRemember() {
    var nodesDb = mock(CollectorNodeMonitorJdbcRepository.class);
    var client = mock(CollectorNodeTransport.class);
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, org.springframework.transaction.support.TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    doAnswer(
            inv -> {
              inv.getArgument(0, java.util.function.Consumer.class)
                  .accept(new SimpleTransactionStatus());
              return null;
            })
        .when(tx)
        .executeWithoutResult(any());
    RecoverySettings policy =
        new RecoverySettings(
            true, Duration.ofSeconds(30), Duration.ofSeconds(10), Duration.ofMinutes(2), 3, 5, 3);
    OrchestrationSettings nodes =
        new OrchestrationSettings(
            true,
            "d",
            "r",
            Duration.ofHours(1),
            Duration.ofSeconds(30),
            Duration.ofSeconds(5),
            Duration.ofSeconds(2),
            Duration.ofSeconds(5),
            true,
            List.of(
                new OrchestrationSettings.Node(
                    "node-a",
                    "d",
                    URI.create("http://n"),
                    true,
                    "service-token-01234567890123456789")),
            List.of());
    CollectorNodeEligibility eligibility = mock(CollectorNodeEligibility.class);
    when(eligibility.eligible("node-a")).thenReturn(true);
    var monitor =
        new CollectorNodeMonitor(
            new CollectorMonitorDependencies(nodesDb, nodes, policy, client),
            tx,
            mock(AssignmentRecovery.class),
            mock(CollectorResultIngestion.class),
            mock(CollectorAttemptReconciler.class),
            eligibility,
            Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC));
    assertThat(eligibility.eligible("node-a")).isTrue();
    when(nodesDb.claimHealthCheck("node-a")).thenReturn(List.of(1L));
    when(client.ready(eq("node-a"), any())).thenReturn(true);
    when(nodesDb.attemptsDue(30_000L, 5)).thenReturn(List.of());
    monitor.tick();
    verify(nodesDb).recordHealthResult(eq(true), eq(30_000L), eq("node-a"), anyString(), eq(2L));
    UUID job = UUID.randomUUID();
    UUID attempt = UUID.randomUUID();
    UUID collector = UUID.randomUUID();
    when(nodesDb.lockTask(job))
        .thenReturn(List.of(new LockedTaskAttemptRef(1L, attempt, "RUNNING")));
    when(nodesDb.lockAttemptCollectorJob(attempt)).thenReturn(List.of(collector));
    JobStatus status =
        new JobStatus(
            VERSION,
            collector,
            job,
            attempt,
            JobState.RUNNING,
            Instant.parse("2026-06-01T11:59:00Z"),
            null,
            null);
    ReflectionTestUtils.invokeMethod(monitor, "remember", status);
    verify(nodesDb).rememberProgress(eq(collector), any(), eq("RUNNING"), eq(attempt));

    when(client.ready(eq("node-a"), any())).thenThrow(new IllegalStateException("down"));
    monitor.tick();
    verify(nodesDb).recordHealthResult(eq(false), eq(30_000L), eq("node-a"), anyString(), eq(2L));

    when(nodesDb.lockTask(job)).thenReturn(List.of());
    ReflectionTestUtils.invokeMethod(monitor, "remember", status);
    when(nodesDb.lockTask(job))
        .thenReturn(List.of(new LockedTaskAttemptRef(1L, attempt, "RUNNING")));
    when(nodesDb.lockAttemptCollectorJob(attempt)).thenReturn(List.of());
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> ReflectionTestUtils.invokeMethod(monitor, "remember", status))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Collector job identity changed");
  }
}
