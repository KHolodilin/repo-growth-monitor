package com.kholodilin.collector.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.model.*;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.service.collection.AssignedTaskCollectionService;
import java.net.URI;
import java.time.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class JobExecutionServiceTest {
  JobQueue queue = mock(JobQueue.class);
  AssignedTaskCollectionService collector = mock(AssignedTaskCollectionService.class);
  JsonMapper json = JsonMapper.builder().build();
  static final RetrySettings RETRY =
      new RetrySettings(5, Duration.ofSeconds(5), Duration.ofMinutes(5), 2.0, 0.2);
  static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
  static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  ExecutionSettings properties = settings(Duration.ofMinutes(1), Duration.ofSeconds(10));

  static ExecutionSettings settings(Duration lease, Duration requestTimeout) {
    return new ExecutionSettings(
        URI.create("https://api.github.com"),
        lease,
        Duration.ofMillis(250),
        requestTimeout,
        5,
        5,
        5 * 1024 * 1024);
  }

  JobRequest job =
      new JobRequest(
          VERSION,
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          TaskType.STATS,
          new RepositoryTarget("202", "owner", "repo"),
          LocalDate.of(2026, 12, 8),
          1,
          Parameters.repository(),
          "rgm-results",
          NOW.plusSeconds(3600));
  JobQueue.Lease lease =
      new JobQueue.Lease(
          1,
          "worker",
          1,
          json.writeValueAsString(job),
          job.deadlineAt(),
          "rgm",
          UUID.randomUUID(),
          0);

  ObservationCheckpoint checkpoints = mock(ObservationCheckpoint.class);

  JobPollExecutor pollExecutor() {
    return new JobPollExecutor(queue, collector, checkpoints, properties, RETRY, json, CLOCK);
  }

  JobExecutionService execution() {
    return new JobExecutionService(
        queue, properties, pollExecutor(), Executors.newSingleThreadScheduledExecutor());
  }

  JobExecutionService execution(ScheduledExecutorService heartbeats) {
    return new JobExecutionService(queue, properties, pollExecutor(), heartbeats);
  }

  JobExecutionService execution(ExecutionSettings settings) {
    return new JobExecutionService(
        queue,
        settings,
        new JobPollExecutor(queue, collector, checkpoints, settings, RETRY, json, CLOCK),
        Executors.newSingleThreadScheduledExecutor());
  }

  JobExecutionService execution(ExecutionSettings settings, ScheduledExecutorService heartbeats) {
    return new JobExecutionService(
        queue,
        settings,
        new JobPollExecutor(queue, collector, checkpoints, settings, RETRY, json, CLOCK),
        heartbeats);
  }

  JobExecutionService execution(Clock clock) {
    return new JobExecutionService(
        queue,
        properties,
        new JobPollExecutor(queue, collector, checkpoints, properties, RETRY, json, clock),
        Executors.newSingleThreadScheduledExecutor());
  }

  JobExecutionService execution(RetrySettings retry, Clock clock) {
    return new JobExecutionService(
        queue,
        properties,
        new JobPollExecutor(queue, collector, checkpoints, properties, retry, json, clock),
        Executors.newSingleThreadScheduledExecutor());
  }

  @BeforeEach
  void setup() {
    when(queue.claim(anyString(), any())).thenReturn(Optional.of(lease));
    when(queue.renew(any(), any())).thenReturn(true);
  }

  @Test
  void completionStoresOneImmutableDeliveryEnvelope() {
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenReturn(
            Snapshot.of(
                Instant.now(),
                true,
                Map.of(Metric.STARS, 0L),
                null,
                List.of(),
                List.of(),
                List.of(),
                null,
                null));
    try (var executor = execution()) {
      assertThat(executor.poll("worker")).isTrue();
    }
    var payload = ArgumentCaptor.forClass(String.class);
    verify(queue).complete(eq(lease), eq(LocalJobState.SUCCEEDED), any(), any(), payload.capture());
    var result = json.readValue(payload.getValue(), ResultDelivery.class);
    assertThat(result.collectorJobId()).isEqualTo(lease.publicId());
    assertThat(result.jobId()).isEqualTo(job.jobId());
    assertThat(result.snapshot().metrics()).containsEntry(Metric.STARS, 0L);
  }

  @Test
  void quotaWaitingDoesNotSpendTechnicalRetryBudget() {
    Instant next = Instant.now().plusSeconds(60);
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenThrow(new GitHubRateLimitedException(next));
    try (var executor = execution()) {
      executor.poll("worker");
    }
    verify(queue).retry(lease, next, false);
    verify(queue, never()).complete(any(), any(), any(), any(), anyString());
  }

  @Test
  void permanentPermissionFailureDoesNotRepeatGitHubCollection() {
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenThrow(new GitHubPermissionDeniedException());
    try (var executor = execution()) {
      executor.poll("worker");
    }
    verify(queue)
        .complete(eq(lease), eq(LocalJobState.FAILED), any(), any(), contains("PERMISSION_DENIED"));
    verify(queue, never()).retry(any(), any(), anyBoolean());
  }

  @Test
  void missingBindingCancelsWithoutBoundedRetry() {
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenThrow(new BindingMissingException());
    try (var executor = execution()) {
      executor.poll("worker");
    }
    var payload = ArgumentCaptor.forClass(String.class);
    verify(queue).complete(eq(lease), eq(LocalJobState.CANCELLED), any(), any(), payload.capture());
    verify(queue, never()).retry(any(), any(), anyBoolean());
    assertThat(payload.getValue()).contains("binding number is missing");
  }

  @Test
  void missingBindingAfterLeaseLossDoesNotCompleteTheJob() {
    var shortLease = settings(Duration.ofMillis(90), Duration.ofMillis(20));
    AtomicReference<Runnable> heartbeat = new AtomicReference<>();
    ScheduledExecutorService controllable = controllableHeartbeats(heartbeat);
    when(queue.renew(any(), any())).thenReturn(false);
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenAnswer(invocation -> {
          heartbeat.get().run();
          throw new BindingMissingException();
        });
    try (var executor = execution(shortLease, controllable)) {
      executor.poll("worker");
    }
    verify(queue, never()).complete(any(), any(), any(), any(), anyString());
  }

  @Test
  void technicalFailuresUseBoundedRetriesAndSanitizedPayloads() {
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenThrow(new RuntimeException("secret-must-not-be-saved"));
    try (var executor = execution()) {
      executor.poll("worker");
    }
    verify(queue).retry(eq(lease), any(), eq(true));
    var exhausted =
        new JobQueue.Lease(
            lease.id(),
            lease.owner(),
            5,
            lease.payload(),
            lease.deadline(),
            lease.origin(),
            lease.publicId(),
            4);
    when(queue.claim(anyString(), any())).thenReturn(Optional.of(exhausted));
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenThrow(new RuntimeException("secret-must-not-be-saved"));
    try (var executor = execution()) {
      executor.poll("worker");
    }
    var payload = ArgumentCaptor.forClass(String.class);
    verify(queue)
        .complete(eq(exhausted), eq(LocalJobState.FAILED), any(), any(), payload.capture());
    assertThat(payload.getValue()).doesNotContain("secret-must-not-be-saved");
  }

  @Test
  void longWorkRenewsLeaseAndLostOwnershipPreventsCompletion() {
    var shortLease = settings(Duration.ofMillis(90), Duration.ofMillis(20));
    AtomicReference<Runnable> heartbeat = new AtomicReference<>();
    ScheduledExecutorService controllable = controllableHeartbeats(heartbeat);

    when(queue.renew(any(), any())).thenReturn(true);
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenAnswer(invocation -> {
          heartbeat.get().run();
          heartbeat.get().run();
          return Snapshot.of(
              CLOCK.instant(), true, Map.of(), null, List.of(), List.of(), List.of(), null, null);
        });
    try (var executor = execution(shortLease, controllable)) {
      executor.poll("worker");
    }
    verify(queue, atLeast(2)).renew(lease, shortLease.lease());
    verify(queue).complete(eq(lease), eq(LocalJobState.SUCCEEDED), any(), any(), anyString());

    reset(queue, collector);
    when(queue.claim(anyString(), any())).thenReturn(Optional.of(lease));
    heartbeat.set(null);
    controllable = controllableHeartbeats(heartbeat);
    when(queue.renew(any(), any())).thenReturn(false);
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenAnswer(invocation -> {
          heartbeat.get().run();
          return Snapshot.of(
              CLOCK.instant(), true, Map.of(), null, List.of(), List.of(), List.of(), null, null);
        });
    try (var executor = execution(shortLease, controllable)) {
      executor.poll("worker");
    }
    verify(queue, never()).complete(any(), any(), any(), any(), anyString());
  }

  @SuppressWarnings("unchecked")
  private static ScheduledExecutorService controllableHeartbeats(
      AtomicReference<Runnable> heartbeat) {
    ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    when(scheduler.scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(), any()))
        .thenAnswer(invocation -> {
          heartbeat.set(invocation.getArgument(0));
          return mock(java.util.concurrent.ScheduledFuture.class);
        });
    when(scheduler.shutdownNow()).thenReturn(List.of());
    return scheduler;
  }

  @Test
  void permanentSourceFailuresMapToSemanticErrorCodesWithoutRetry() {
    Map<RuntimeException, String> expected = new LinkedHashMap<>();
    expected.put(new GitHubAuthenticationFailedException(), "AUTHENTICATION_FAILED");
    expected.put(new GitHubNotFoundException(), "SOURCE_NOT_FOUND");
    expected.put(new GitHubPermissionDeniedException(), "PERMISSION_DENIED");
    expected.forEach((error, code) -> {
      reset(queue, collector);
      when(queue.claim(anyString(), any())).thenReturn(Optional.of(lease));
      when(queue.renew(any(), any())).thenReturn(true);
      when(collector.collect(any(CollectionContext.class), eq(job))).thenThrow(error);
      try (var executor = execution()) {
        executor.poll("worker");
      }
      verify(queue).complete(eq(lease), eq(LocalJobState.FAILED), any(), any(), contains(code));
      verify(queue, never()).retry(any(), any(), anyBoolean());
    });
  }

  @Test
  void oversizedSourceResponseAndOversizedCollectionBecomeInvalidRequest() {
    for (RuntimeException error :
        List.of(new GitHubResponseTooLargeException(), new PayloadTooLarge())) {
      reset(queue, collector);
      when(queue.claim(anyString(), any())).thenReturn(Optional.of(lease));
      when(queue.renew(any(), any())).thenReturn(true);
      when(collector.collect(any(CollectionContext.class), eq(job))).thenThrow(error);
      try (var executor = execution()) {
        executor.poll("worker");
      }
      verify(queue)
          .complete(eq(lease), eq(LocalJobState.FAILED), any(), any(), contains("INVALID_REQUEST"));
      verify(queue, never()).retry(any(), any(), anyBoolean());
    }
  }

  @Test
  void temporarySourceOutageSpendsTheTechnicalRetryBudget() {
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenThrow(new GitHubSourceUnavailableException());
    try (var executor = execution()) {
      executor.poll("worker");
    }
    verify(queue).retry(eq(lease), any(), eq(true));
    verify(queue, never()).complete(any(), any(), any(), any(), anyString());
  }

  @Test
  void rateLimitDeferralInThePastIsPushedToTheNextSecond() {
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenThrow(new GitHubRateLimitedException(NOW.minusSeconds(30)));
    try (var executor = execution()) {
      executor.poll("worker");
    }
    var next = ArgumentCaptor.forClass(Instant.class);
    verify(queue).retry(eq(lease), next.capture(), eq(false));
    assertThat(next.getValue()).isAfter(NOW.minusSeconds(1));
  }

  @Test
  void expiredDeadlineFailsWithoutCollecting() {
    var late =
        new JobRequest(
            VERSION,
            job.requestId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            job.repository(),
            job.businessDate(),
            1,
            job.parameters(),
            job.destinationRef(),
            NOW.minusSeconds(1));
    var expired =
        new JobQueue.Lease(
            1,
            "worker",
            1,
            json.writeValueAsString(late),
            late.deadlineAt(),
            "rgm",
            UUID.randomUUID(),
            0);
    when(queue.claim(anyString(), any())).thenReturn(Optional.of(expired));
    try (var executor = execution()) {
      executor.poll("worker");
    }
    verify(collector, never()).collect(any(), any());
    verify(queue)
        .complete(
            eq(expired), eq(LocalJobState.FAILED), any(), any(), contains("DEADLINE_EXCEEDED"));
  }

  @Test
  void deadlineCompleteFailureUsesTechnicalRetryBackoff() {
    Instant now = Instant.parse("2026-06-01T12:00:00Z");
    Clock fixed = Clock.fixed(now, ZoneOffset.UTC);
    var late =
        new JobRequest(
            VERSION,
            job.requestId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            job.repository(),
            job.businessDate(),
            1,
            job.parameters(),
            job.destinationRef(),
            now.minusSeconds(1));
    var expired =
        new JobQueue.Lease(
            1,
            "worker",
            1,
            json.writeValueAsString(late),
            late.deadlineAt(),
            "rgm",
            UUID.randomUUID(),
            0);
    when(queue.claim(anyString(), any())).thenReturn(Optional.of(expired));
    doThrow(new IllegalStateException("queue down"))
        .when(queue)
        .complete(
            eq(expired), eq(LocalJobState.FAILED), any(), any(), contains("DEADLINE_EXCEEDED"));

    try (var executor = execution(fixed)) {
      assertThat(executor.poll("worker")).isTrue();
    }

    verify(collector, never()).collect(any(), any());
    var next = ArgumentCaptor.forClass(Instant.class);
    verify(queue).retry(eq(expired), next.capture(), eq(true));
    assertThat(next.getValue()).isAfter(now);
  }

  @Test
  void unreadablePayloadIsDeferredNotFailedOrCollected() {
    var broken =
        new JobQueue.Lease(1, "worker", 1, "not-json", Instant.now(), "rgm", UUID.randomUUID(), 0);
    when(queue.claim(anyString(), any())).thenReturn(Optional.of(broken));
    try (var executor = execution()) {
      assertThat(executor.poll("worker")).isTrue();
    }
    verify(queue).retry(eq(broken), any(), eq(true));
    verifyNoInteractions(collector);
  }

  @Test
  void emptyQueueReportsNoWork() {
    when(queue.claim(anyString(), any())).thenReturn(Optional.empty());
    try (var executor = execution()) {
      assertThat(executor.poll("worker")).isFalse();
    }
  }

  @Test
  void deadlineAtExactClockInstantFailsWithoutCollecting() {
    Instant now = Instant.parse("2026-06-01T12:00:00Z");
    Clock fixed = Clock.fixed(now, ZoneOffset.UTC);
    var boundary =
        new JobRequest(
            VERSION,
            job.requestId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            job.repository(),
            job.businessDate(),
            1,
            job.parameters(),
            job.destinationRef(),
            now);
    var claimed =
        new JobQueue.Lease(
            1,
            "worker",
            1,
            json.writeValueAsString(boundary),
            boundary.deadlineAt(),
            "rgm",
            UUID.randomUUID(),
            0);
    when(queue.claim(anyString(), any())).thenReturn(Optional.of(claimed));
    try (var executor = execution(fixed)) {
      executor.poll("worker");
    }
    verify(collector, never()).collect(any(), any());
    verify(queue)
        .complete(
            eq(claimed), eq(LocalJobState.FAILED), any(), any(), contains("DEADLINE_EXCEEDED"));
  }

  @Test
  void deadlineAfterClockInstantAllowsCollection() {
    Instant now = Instant.parse("2026-06-01T12:00:00Z");
    Clock fixed = Clock.fixed(now, ZoneOffset.UTC);
    var open =
        new JobRequest(
            VERSION,
            job.requestId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            job.repository(),
            job.businessDate(),
            1,
            job.parameters(),
            job.destinationRef(),
            now.plusSeconds(1));
    var claimed =
        new JobQueue.Lease(
            1,
            "worker",
            1,
            json.writeValueAsString(open),
            open.deadlineAt(),
            "rgm",
            UUID.randomUUID(),
            0);
    when(queue.claim(anyString(), any())).thenReturn(Optional.of(claimed));
    when(collector.collect(any(CollectionContext.class), eq(open)))
        .thenReturn(
            Snapshot.of(
                now,
                true,
                Map.of(Metric.STARS, 1L),
                null,
                List.of(),
                List.of(),
                List.of(),
                null,
                null));
    try (var executor = execution(fixed)) {
      executor.poll("worker");
    }
    verify(collector).collect(any(CollectionContext.class), eq(open));
    verify(queue).complete(eq(claimed), eq(LocalJobState.SUCCEEDED), any(), any(), anyString());
  }

  @Test
  void technicalRetryScheduleUsesInjectedClock() {
    Instant now = Instant.parse("2026-06-01T12:00:00Z");
    Clock fixed = Clock.fixed(now, ZoneOffset.UTC);
    RetrySettings deterministic =
        new RetrySettings(5, Duration.ofSeconds(5), Duration.ofMinutes(5), 2.0, 0);
    when(collector.collect(any(CollectionContext.class), eq(job)))
        .thenThrow(new GitHubSourceUnavailableException());
    try (var executor = execution(deterministic, fixed)) {
      executor.poll("worker");
    }
    verify(queue).retry(eq(lease), eq(now.plusSeconds(5)), eq(true));
  }
}
