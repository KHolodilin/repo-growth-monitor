package com.kholodilin.collector.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.repository.InMemoryObservationStore;
import com.kholodilin.collector.repository.InMemoryPersistenceStore;
import com.kholodilin.idempotency.model.IdempotencyKey;
import com.kholodilin.idempotency.model.IdempotencyStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * U06 — a checkpoint survives WAIT/retry, a terminal release clears it once, and a live PROCESSING
 * idempotency row is not purged.
 */
class CheckpointRetentionTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

  @Test
  void checkpointSurvivesReloadAndTerminalReleaseIsIdempotent() {
    var store = new InMemoryObservationStore(1024, Clock.fixed(NOW, ZoneOffset.UTC));
    var checkpoints = new ObservationCheckpoint(store, JsonMapper.builder().build());
    var context = new CollectionContext("rgm", 7L);
    var loads = new AtomicInteger();

    assertThat(
            checkpoints.get(
                context,
                "page-1",
                String.class,
                () -> {
                  loads.incrementAndGet();
                  return "alpha";
                }))
        .isEqualTo("alpha");
    assertThat(
            checkpoints.get(
                context,
                "page-1",
                String.class,
                () -> {
                  loads.incrementAndGet();
                  return "beta";
                }))
        .isEqualTo("alpha");
    assertThat(loads).hasValue(1);

    checkpoints.release(context);
    checkpoints.release(context);
    assertThat(
            checkpoints.get(
                context,
                "page-1",
                String.class,
                () -> {
                  loads.incrementAndGet();
                  return "gamma";
                }))
        .isEqualTo("gamma");
    assertThat(loads).hasValue(2);
  }

  @Test
  void processingIdempotencyRowSurvivesRetentionSweep() {
    var memory = new InMemoryPersistenceStore();
    var live = new IdempotencyKey("ACCEPT_COLLECTOR_JOB", "u06-live");
    var done = new IdempotencyKey("ACCEPT_COLLECTOR_JOB", "u06-done");
    Instant created = Instant.parse("2026-01-01T00:00:00Z");
    memory.acquire(live, "hash-live", created, Instant.parse("2026-01-02T00:00:00Z"));
    memory.acquire(done, "hash-done", created, Instant.parse("2026-01-02T00:00:00Z"));
    memory.complete(done, "Accepted", "{}", created.plusSeconds(1));

    assertThat(memory.purgeExpired(Instant.parse("2027-01-01T00:00:00Z"))).isEqualTo(1);
    assertThat(memory.find(live).orElseThrow().status()).isEqualTo(IdempotencyStatus.PROCESSING);
    assertThat(memory.find(done)).isEmpty();
  }
}
