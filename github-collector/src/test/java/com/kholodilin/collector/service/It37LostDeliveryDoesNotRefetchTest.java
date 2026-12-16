package com.kholodilin.collector.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.delivery.ResultDeliveryTransport;
import com.kholodilin.collector.model.DeliveryOutcome;
import com.kholodilin.collector.model.DeliverySettings;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.RetrySettings;
import com.kholodilin.collector.repository.InMemoryJobAcceptor;
import com.kholodilin.collector.repository.InMemoryJobDeliveryOps;
import com.kholodilin.collector.repository.InMemoryJobLeaseOps;
import com.kholodilin.collector.repository.InMemoryJobQueries;
import com.kholodilin.collector.repository.InMemoryJobQueue;
import com.kholodilin.collector.repository.InMemoryJobStore;
import com.kholodilin.collector.repository.JobQueue.Submission;
import com.kholodilin.collector.service.collection.AssignedTaskCollectionService;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT37 — a committed result whose delivery response is lost is sent again from the stored envelope.
 * The collector does not call GitHub a second time.
 */
class It37LostDeliveryDoesNotRefetchTest {
  @Test
  void lostDeliveryResponseReplaysTheStoredResultWithoutAnotherCollect() {
    Instant now = Instant.parse("2026-12-16T12:00:00Z");
    MutableClock clock = new MutableClock(now);
    JsonMapper json = JsonMapper.builder().build();
    InMemoryJobQueue queue = queue(clock, json);
    JobRequest job =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            TaskType.STATS,
            new RepositoryTarget("202", "owner", "repo"),
            LocalDate.of(2026, 12, 16),
            1,
            Parameters.repository(),
            "rgm-results",
            now.plusSeconds(3600));
    queue.accept(
        new Submission(
            "rgm",
            job.jobId(),
            job.attemptId(),
            json.writeValueAsString(job),
            "rgm-results",
            job.deadlineAt()));
    AssignedTaskCollectionService collector = mock(AssignedTaskCollectionService.class);
    when(collector.collect(any(), eq(job)))
        .thenReturn(
            Snapshot.of(
                now,
                true,
                Map.of(Metric.STARS, 91L),
                null,
                List.of(),
                List.of(),
                List.of(),
                null,
                null));
    var settings =
        new ExecutionSettings(
            URI.create("https://api.github.com"),
            Duration.ofMinutes(1),
            Duration.ofMillis(250),
            Duration.ofSeconds(10),
            5,
            5,
            5 * 1024 * 1024);
    var executor =
        new JobExecutionService(
            queue,
            settings,
            new JobPollExecutor(
                queue,
                collector,
                mock(ObservationCheckpoint.class),
                settings,
                new RetrySettings(5, Duration.ofSeconds(5), Duration.ofMinutes(5), 2.0, 0.0),
                json,
                clock),
            Executors.newSingleThreadScheduledExecutor());
    ResultDeliveryTransport transport = mock(ResultDeliveryTransport.class);
    when(transport.deliver(any(), any(), any()))
        .thenReturn(DeliveryOutcome.RETRYABLE, DeliveryOutcome.DELIVERED);
    var delivery =
        new ResultDeliveryService(
            queue,
            new DeliverySettings(
                Duration.ofSeconds(30),
                Duration.ofMillis(10),
                new RetrySettings(3, Duration.ofMillis(1), Duration.ofSeconds(10), 2.0, 0.0),
                List.of()),
            transport,
            clock);
    try {
      assertThat(executor.poll("worker")).isTrue();
      assertThat(executor.poll("worker")).isFalse();
      assertThat(delivery.poll("delivery")).isTrue();
      clock.set(now.plusMillis(5));
      assertThat(executor.poll("worker")).isFalse();
      assertThat(delivery.poll("delivery")).isTrue();
      assertThat(executor.poll("worker")).isFalse();
    } finally {
      executor.close();
    }
    verify(collector, times(1)).collect(any(), eq(job));
    ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
    verify(transport, times(2)).deliver(eq("rgm"), eq("rgm-results"), payload.capture());
    assertThat(payload.getAllValues()).hasSize(2);
    assertThat(payload.getAllValues().get(0)).isEqualTo(payload.getAllValues().get(1));
    assertThat(payload.getValue()).contains("\"STARS\":91");
  }

  private static InMemoryJobQueue queue(Clock clock, JsonMapper json) {
    var store = new InMemoryJobStore(clock, json);
    var limits =
        new com.kholodilin.collector.model.InMemoryJobQueueSettings(10, 1024 * 1024, 64 * 1024);
    return new InMemoryJobQueue(
        store,
        new InMemoryJobAcceptor(limits, store),
        new InMemoryJobLeaseOps(limits, store),
        new InMemoryJobDeliveryOps(store),
        new InMemoryJobQueries(store));
  }

  private static final class MutableClock extends Clock {
    private final AtomicReference<Instant> now;

    MutableClock(Instant initial) {
      this.now = new AtomicReference<>(initial);
    }

    void set(Instant instant) {
      now.set(instant);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now.get();
    }
  }
}
