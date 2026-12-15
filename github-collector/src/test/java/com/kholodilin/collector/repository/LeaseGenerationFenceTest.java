package com.kholodilin.collector.repository;

import static com.kholodilin.collector.repository.JobQueue.Lease;
import static com.kholodilin.collector.repository.JobQueue.Submission;
import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.model.WorkQueue;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** U05 — stale generation cannot renew, complete, retry, or archive after reclaim. */
class LeaseGenerationFenceTest {
  private static final Duration LEASE = Duration.ofSeconds(5);
  private static final Instant DEADLINE = Instant.parse("2027-01-01T00:00:00Z");

  private MutableClock clock;
  private InMemoryJobQueue queue;

  @BeforeEach
  void setUp() {
    clock = new MutableClock(Instant.parse("2026-06-01T12:00:00Z"));
    var settings =
        new com.kholodilin.collector.model.InMemoryJobQueueSettings(20, 1 << 20, 1 << 16);
    var store = new InMemoryJobStore(clock, JsonMapper.builder().build());
    queue =
        new InMemoryJobQueue(
            store,
            new InMemoryJobAcceptor(settings, store),
            new InMemoryJobLeaseOps(settings, store),
            new InMemoryJobDeliveryOps(store),
            new InMemoryJobQueries(store));
  }

  @Test
  void staleOwnerCannotMutateAfterGenerationBump() {
    queue.accept(
        new Submission(
            "rgm",
            UUID.randomUUID(),
            UUID.randomUUID(),
            "{\"t\":\"STATS\"}",
            "rgm-results",
            DEADLINE,
            WorkQueue.METRICS));
    Lease old = queue.claim("old-worker", LEASE, WorkQueue.METRICS).orElseThrow();
    clock.advance(Duration.ofSeconds(6));
    Lease current = queue.claim("new-worker", LEASE, WorkQueue.METRICS).orElseThrow();
    assertThat(current.generation()).isGreaterThan(old.generation());

    assertThat(queue.renew(old, LEASE)).isFalse();
    assertThat(queue.retry(old, clock.instant().plusSeconds(10), true)).isFalse();
    assertThat(
            queue.complete(
                old,
                LocalJobState.SUCCEEDED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "{\"ok\":true}"))
        .isFalse();
    assertThat(queue.archive(old.id(), old.generation())).isFalse();

    assertThat(queue.renew(current, LEASE)).isTrue();
  }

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
