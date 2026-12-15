package com.kholodilin.collector.repository;

import static com.kholodilin.collector.repository.JobQueue.Lease;
import static com.kholodilin.collector.repository.JobQueue.Submission;
import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.WorkQueue;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * U04 — WAIT releases the worker (lease cleared via retry without failure); cancel/remove clears
 * the deferred job; a later wake does not duplicate the attempt.
 */
class JobWaitCancelTest {
  private static final Duration LEASE = Duration.ofMinutes(1);
  private static final Instant DEADLINE = Instant.parse("2027-01-01T00:00:00Z");

  private MutableClock clock;
  private InMemoryJobQueue queue;
  private InMemoryJobStore store;

  @BeforeEach
  void setUp() {
    clock = new MutableClock(Instant.parse("2026-06-01T12:00:00Z"));
    var settings =
        new com.kholodilin.collector.model.InMemoryJobQueueSettings(50, 1 << 20, 1 << 16);
    store = new InMemoryJobStore(clock, JsonMapper.builder().build());
    queue =
        new InMemoryJobQueue(
            store,
            new InMemoryJobAcceptor(settings, store),
            new InMemoryJobLeaseOps(settings, store),
            new InMemoryJobDeliveryOps(store),
            new InMemoryJobQueries(store));
  }

  @Test
  void waitReleasesWorkerWithoutCountingFailure() {
    UUID attempt = UUID.randomUUID();
    queue.accept(
        new Submission(
            "rgm",
            UUID.randomUUID(),
            attempt,
            "{\"t\":\"STATS\"}",
            "rgm-results",
            DEADLINE,
            WorkQueue.METRICS));
    Lease lease = queue.claim("worker-a", LEASE, WorkQueue.METRICS).orElseThrow();
    Instant wake = clock.instant().plusSeconds(30);
    assertThat(queue.retry(lease, wake, false)).isTrue();
    assertThat(queue.claim("worker-b", LEASE, WorkQueue.METRICS)).isEmpty();
    clock.advance(Duration.ofSeconds(31));
    Lease again = queue.claim("worker-b", LEASE, WorkQueue.METRICS).orElseThrow();
    assertThat(again.publicId()).isEqualTo(lease.publicId());
    assertThat(again.failures()).isZero();
    assertThat(again.generation()).isGreaterThan(lease.generation());
  }

  @Test
  void cancelTerminalClearsDeferredWakeWithoutDuplicate() {
    UUID jobId = UUID.randomUUID();
    UUID attempt = UUID.randomUUID();
    String payload = "{\"t\":\"STATS\"}";
    queue.accept(
        new Submission("rgm", jobId, attempt, payload, "rgm-results", DEADLINE, WorkQueue.METRICS));
    Lease lease = queue.claim("worker-a", LEASE, WorkQueue.METRICS).orElseThrow();
    Instant wake = clock.instant().plusSeconds(60);
    assertThat(queue.retry(lease, wake, false)).isTrue();
    clock.advance(Duration.ofSeconds(61));
    Lease woken = queue.claim("worker-a", LEASE, WorkQueue.METRICS).orElseThrow();
    assertThat(
            queue.complete(
                woken,
                com.kholodilin.collector.model.LocalJobState.CANCELLED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "{\"cancelled\":true}"))
        .isTrue();
    assertThat(queue.claim("worker-a", LEASE, WorkQueue.METRICS)).isEmpty();
    var replay =
        queue.accept(
            new Submission(
                "rgm", jobId, attempt, payload, "rgm-results", DEADLINE, WorkQueue.METRICS));
    // Same attempt must not create a second live execution slot.
    assertThat(replay.replay()).isTrue();
    assertThat(queue.claim("worker-a", LEASE, WorkQueue.METRICS)).isEmpty();
  }

  /** Mutable clock for WAIT wake tests. */
  static final class MutableClock extends Clock {
    private Instant instant;

    MutableClock(Instant start) {
      this.instant = start;
    }

    void advance(Duration by) {
      instant = instant.plus(by);
    }

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return instant;
    }
  }
}
