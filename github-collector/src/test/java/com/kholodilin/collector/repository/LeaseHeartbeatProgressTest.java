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

/** U30 — lease renew (heartbeat) must not advance progressAt; markProgress does. */
class LeaseHeartbeatProgressTest {
  private static final Duration LEASE = Duration.ofMinutes(1);
  private static final Instant DEADLINE = Instant.parse("2027-01-01T00:00:00Z");

  private MutableClock clock;
  private InMemoryJobStore store;
  private InMemoryJobLeaseOps leases;
  private InMemoryJobQueue queue;

  @BeforeEach
  void setUp() {
    clock = new MutableClock(Instant.parse("2026-06-01T12:00:00Z"));
    var settings =
        new com.kholodilin.collector.model.InMemoryJobQueueSettings(20, 1 << 20, 1 << 16);
    store = new InMemoryJobStore(clock, JsonMapper.builder().build());
    leases = new InMemoryJobLeaseOps(settings, store);
    queue =
        new InMemoryJobQueue(
            store,
            new InMemoryJobAcceptor(settings, store),
            leases,
            new InMemoryJobDeliveryOps(store),
            new InMemoryJobQueries(store));
  }

  @Test
  void renewDoesNotAdvanceProgressTimestamp() {
    queue.accept(
        new Submission(
            "rgm",
            UUID.randomUUID(),
            UUID.randomUUID(),
            "{\"t\":\"STATS\"}",
            "rgm-results",
            DEADLINE,
            WorkQueue.METRICS));
    Lease lease = queue.claim("worker", LEASE, WorkQueue.METRICS).orElseThrow();
    Instant progressAtClaim = store.findById(lease.id()).progressAt;
    clock.advance(Duration.ofSeconds(10));
    assertThat(queue.renew(lease, LEASE)).isTrue();
    assertThat(store.findById(lease.id()).progressAt).isEqualTo(progressAtClaim);
    assertThat(store.findById(lease.id()).lockedUntil).isAfter(progressAtClaim);
  }

  @Test
  void markProgressAdvancesProgressTimestamp() {
    queue.accept(
        new Submission(
            "rgm",
            UUID.randomUUID(),
            UUID.randomUUID(),
            "{\"t\":\"STATS\"}",
            "rgm-results",
            DEADLINE,
            WorkQueue.METRICS));
    Lease lease = queue.claim("worker", LEASE, WorkQueue.METRICS).orElseThrow();
    Instant before = store.findById(lease.id()).progressAt;
    clock.advance(Duration.ofSeconds(5));
    assertThat(leases.markProgress(lease)).isTrue();
    assertThat(store.findById(lease.id()).progressAt).isAfter(before);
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
