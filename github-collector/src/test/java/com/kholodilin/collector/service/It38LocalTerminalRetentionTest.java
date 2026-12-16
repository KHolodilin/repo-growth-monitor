package com.kholodilin.collector.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.integration.delivery.ResultDeliveryTransport;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.DeliveryOutcome;
import com.kholodilin.collector.model.DeliverySettings;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.model.RetrySettings;
import com.kholodilin.collector.repository.InMemoryJobAcceptor;
import com.kholodilin.collector.repository.InMemoryJobDeliveryOps;
import com.kholodilin.collector.repository.InMemoryJobLeaseOps;
import com.kholodilin.collector.repository.InMemoryJobQueries;
import com.kholodilin.collector.repository.InMemoryJobQueue;
import com.kholodilin.collector.repository.InMemoryJobStore;
import com.kholodilin.collector.repository.InMemoryObservationStore;
import com.kholodilin.collector.repository.InMemoryPersistenceStore;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.repository.JobQueue.Submission;
import com.kholodilin.idempotency.model.IdempotencyKey;
import com.kholodilin.idempotency.model.IdempotencyStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT38 — local CANCELLED and FAILED stay terminal, an unavailable destination does not re-execute,
 * retention keeps a live checkpoint and replay row, and a late old lease cannot complete.
 */
class It38LocalTerminalRetentionTest {
  @Test
  void cancelledFailedUnavailableRetentionAndStaleLeaseStayConsistent() {
    Instant now = Instant.parse("2026-12-16T12:00:00Z");
    MutableClock clock = new MutableClock(now);
    JsonMapper json = JsonMapper.builder().build();
    InMemoryJobQueue queue = queue(clock, json);

    JobQueue.Lease cancelled = claimOnly(queue);
    assertThat(
            queue.complete(
                cancelled, LocalJobState.CANCELLED, UUID.randomUUID(), UUID.randomUUID(), "{}"))
        .isTrue();
    JobQueue.Lease failed = claimOnly(queue);
    assertThat(
            queue.complete(
                failed, LocalJobState.FAILED, UUID.randomUUID(), UUID.randomUUID(), "{}"))
        .isTrue();
    assertThat(queue.claim("later", Duration.ofSeconds(30))).isEmpty();

    JobQueue.Lease unavailable = claimOnly(queue);
    UUID resultId = UUID.randomUUID();
    UUID eventId = UUID.randomUUID();
    assertThat(
            queue.complete(unavailable, LocalJobState.SUCCEEDED, resultId, eventId, "{\"ok\":1}"))
        .isTrue();
    ResultDeliveryTransport transport =
        (origin, destination, payload) -> DeliveryOutcome.DESTINATION_UNAVAILABLE;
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
    assertThat(delivery.poll("delivery")).isTrue();
    assertThat(queue.claim("again", Duration.ofSeconds(30))).isEmpty();

    var observations = new InMemoryObservationStore(1024, clock);
    var checkpoints = new ObservationCheckpoint(observations, json);
    var live = new CollectionContext("rgm", 7L);
    var done = new CollectionContext("rgm", 8L);
    var loads = new AtomicInteger();
    assertThat(
            checkpoints.get(
                live,
                "page",
                String.class,
                () -> {
                  loads.incrementAndGet();
                  return "kept";
                }))
        .isEqualTo("kept");
    checkpoints.get(done, "page", String.class, () -> "gone");
    checkpoints.release(done);
    assertThat(
            checkpoints.get(
                live,
                "page",
                String.class,
                () -> {
                  loads.incrementAndGet();
                  return "replaced";
                }))
        .isEqualTo("kept");
    assertThat(loads).hasValue(1);
    assertThat(checkpoints.get(done, "page", String.class, () -> "rebuilt")).isEqualTo("rebuilt");

    var memory = new InMemoryPersistenceStore();
    var active = new IdempotencyKey("ACCEPT_COLLECTOR_JOB", "it38-live");
    var expired = new IdempotencyKey("ACCEPT_COLLECTOR_JOB", "it38-done");
    Instant created = Instant.parse("2026-01-01T00:00:00Z");
    memory.acquire(active, "hash-live", created, Instant.parse("2026-01-02T00:00:00Z"));
    memory.acquire(expired, "hash-done", created, Instant.parse("2026-01-02T00:00:00Z"));
    memory.complete(expired, "Accepted", "{}", created.plusSeconds(1));
    assertThat(memory.purgeExpired(Instant.parse("2027-01-01T00:00:00Z"))).isEqualTo(1);
    assertThat(memory.find(active).orElseThrow().status()).isEqualTo(IdempotencyStatus.PROCESSING);
    assertThat(memory.find(expired)).isEmpty();

    JobQueue.Lease first = claimOnly(queue);
    clock.set(now.plusSeconds(5));
    assertThat(
            queue.complete(
                first,
                LocalJobState.SUCCEEDED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "{\"late\":1}"))
        .isFalse();
    JobQueue.Lease replacement = queue.claim("recovery", Duration.ofSeconds(30)).orElseThrow();
    assertThat(replacement.generation()).isNotEqualTo(first.generation());
    assertThat(
            queue.complete(
                first,
                LocalJobState.SUCCEEDED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "{\"late\":2}"))
        .isFalse();
    assertThat(
            queue.complete(
                replacement,
                LocalJobState.SUCCEEDED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "{\"current\":1}"))
        .isTrue();
    assertThat(queue.claim("recovery", Duration.ofSeconds(30))).isEmpty();
  }

  private static JobQueue.Lease claimOnly(InMemoryJobQueue queue) {
    queue.accept(
        new Submission(
            "rgm",
            UUID.randomUUID(),
            UUID.randomUUID(),
            "{}",
            "rgm-results",
            Instant.parse("2027-01-01T00:00:00Z")));
    return queue.claim("worker", Duration.ofSeconds(1)).orElseThrow();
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
