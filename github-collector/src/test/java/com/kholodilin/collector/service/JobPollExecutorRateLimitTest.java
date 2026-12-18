package com.kholodilin.collector.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.model.QuotaIdentityUnclassifiedException;
import com.kholodilin.collector.model.RetrySettings;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.service.collection.AssignedTaskCollectionService;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class JobPollExecutorRateLimitTest {
  private final Clock clock = Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"), ZoneOffset.UTC);
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void rateLimitWaitsWithoutSpendingATechnicalAttempt() throws Exception {
    JobQueue queue = mock(JobQueue.class);
    AssignedTaskCollectionService collector = mock(AssignedTaskCollectionService.class);
    Instant retryAt = Instant.parse("2026-12-17T12:01:00Z");
    when(collector.collect(any(), any())).thenThrow(new GitHubRateLimitedException(retryAt));
    JobPollExecutor executor = executor(queue, collector);
    JobQueue.Lease lease = lease(TaskType.STATS);

    executor.execute(lease, new AtomicBoolean(true), mock(ScheduledFuture.class));

    verify(queue).retry(eq(lease), eq(retryAt), eq(false));
  }

  @Test
  void technicalFailureCountsAgainstTheAttemptBudget() throws Exception {
    JobQueue queue = mock(JobQueue.class);
    AssignedTaskCollectionService collector = mock(AssignedTaskCollectionService.class);
    when(collector.collect(any(), any())).thenThrow(new GitHubSourceUnavailableException());
    when(queue.retry(any(), any(), eq(true))).thenReturn(true);
    JobPollExecutor executor = executor(queue, collector);
    JobQueue.Lease lease = lease(TaskType.STATS);

    executor.execute(lease, new AtomicBoolean(true), mock(ScheduledFuture.class));

    verify(queue).retry(eq(lease), any(), eq(true));
    assertThat(lease.failures()).isZero();
  }

  @Test
  void accessCheckCredentialUnavailableFinishesInsteadOfDeferring() throws Exception {
    JobQueue queue = mock(JobQueue.class);
    AssignedTaskCollectionService collector = mock(AssignedTaskCollectionService.class);
    when(collector.collect(any(), any())).thenThrow(new CredentialUnavailableException());
    JobPollExecutor executor = executor(queue, collector);
    JobQueue.Lease lease = lease(TaskType.CHECK_GITHUB_ACCESS);

    executor.execute(lease, new AtomicBoolean(true), mock(ScheduledFuture.class));

    ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
    verify(queue).complete(eq(lease), eq(LocalJobState.FAILED), any(), any(), payload.capture());
    assertThat(payload.getValue()).contains("SOURCE_UNAVAILABLE");
    assertThat(payload.getValue()).contains("Credential is unavailable for the access check.");
  }

  @Test
  void ordinaryCredentialUnavailableStillDefers() throws Exception {
    JobQueue queue = mock(JobQueue.class);
    AssignedTaskCollectionService collector = mock(AssignedTaskCollectionService.class);
    when(collector.collect(any(), any())).thenThrow(new CredentialUnavailableException());
    JobPollExecutor executor = executor(queue, collector);
    JobQueue.Lease lease = lease(TaskType.STATS);

    executor.execute(lease, new AtomicBoolean(true), mock(ScheduledFuture.class));

    verify(queue).retry(eq(lease), eq(clock.instant().plusSeconds(30)), eq(false));
  }

  @Test
  void unclassifiedQuotaIdentitySoftDefersWithoutFinishing() throws Exception {
    JobQueue queue = mock(JobQueue.class);
    AssignedTaskCollectionService collector = mock(AssignedTaskCollectionService.class);
    when(collector.collect(any(), any()))
        .thenThrow(new QuotaIdentityUnclassifiedException("local-existing-token", "TOPIC_WATCH"));
    JobPollExecutor executor = executor(queue, collector);
    JobQueue.Lease lease = lease(TaskType.TOPIC_WATCH);

    executor.execute(lease, new AtomicBoolean(true), mock(ScheduledFuture.class));

    verify(queue).retry(eq(lease), eq(clock.instant().plusSeconds(30)), eq(false));
  }

  private JobPollExecutor executor(JobQueue queue, AssignedTaskCollectionService collector) {
    return new JobPollExecutor(
        queue,
        collector,
        mock(ObservationCheckpoint.class),
        new ExecutionSettings(
            URI.create("http://127.0.0.1:9"),
            Duration.ofMinutes(1),
            Duration.ofMillis(250),
            Duration.ofSeconds(1),
            5,
            5,
            1024),
        new RetrySettings(3, Duration.ofMillis(10), Duration.ofSeconds(1), 2, 0),
        json,
        clock);
  }

  private JobQueue.Lease lease(TaskType type) throws Exception {
    JobRequest job =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            type,
            new RepositoryTarget("202", "owner", "repo"),
            LocalDate.parse("2026-12-17"),
            1,
            parametersFor(type),
            "results",
            clock.instant().plusSeconds(600),
            new AuthorizationScope("ctx", "main"));
    return new JobQueue.Lease(
        1L,
        "collector-a",
        1L,
        json.writeValueAsString(job),
        clock.instant().plusSeconds(600),
        "rgm",
        UUID.randomUUID(),
        0);
  }

  private static Parameters parametersFor(TaskType type) {
    if (type == TaskType.CHECK_GITHUB_ACCESS) {
      return new Parameters("orbit", null, null, null, null, null);
    }
    if (type == TaskType.TOPIC_WATCH) {
      return new Parameters(null, "github-traffic", null, null, null, null);
    }
    return Parameters.repository();
  }
}
