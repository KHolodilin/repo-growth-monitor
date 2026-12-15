package com.kholodilin.collector.repository;

import static com.kholodilin.collector.repository.JobQueue.Submission;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.model.CapacityExceededException;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.model.WorkQueue;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * U29 / IT04 — capacity refusal does not consume an execution attempt; after free capacity the same
 * attempt can be accepted once and replays safely.
 */
class CapacityRefusalAttemptTest {
  private static final Instant DEADLINE = Instant.parse("2027-01-01T00:00:00Z");

  @Test
  void capacityRefusalThenAcceptDoesNotDuplicateAttemptSlot() {
    var settings = new com.kholodilin.collector.model.InMemoryJobQueueSettings(1, 1 << 20, 1 << 16);
    var store =
        new InMemoryJobStore(
            Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC),
            JsonMapper.builder().build());
    var queue =
        new InMemoryJobQueue(
            store,
            new InMemoryJobAcceptor(settings, store),
            new InMemoryJobLeaseOps(settings, store),
            new InMemoryJobDeliveryOps(store),
            new InMemoryJobQueries(store));

    queue.accept(
        new Submission(
            "rgm",
            UUID.randomUUID(),
            UUID.randomUUID(),
            "a",
            "rgm-results",
            DEADLINE,
            WorkQueue.METRICS));

    UUID jobB = UUID.randomUUID();
    UUID attemptB = UUID.randomUUID();
    assertThatThrownBy(() ->
            queue.accept(
                new Submission(
                    "rgm", jobB, attemptB, "b", "rgm-results", DEADLINE, WorkQueue.SEARCH)))
        .isInstanceOf(CapacityExceededException.class);

    var lease = queue.claim("w", Duration.ofMinutes(1), WorkQueue.METRICS).orElseThrow();
    assertThat(
            queue.complete(
                lease,
                LocalJobState.SUCCEEDED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "{\"ok\":true}"))
        .isTrue();
    var delivery = queue.claimDelivery("sender", Duration.ofMinutes(1)).orElseThrow();
    assertThat(queue.acknowledge(delivery)).isTrue();
    assertThat(queue.archive(lease.id(), lease.generation())).isTrue();

    var accepted =
        queue.accept(
            new Submission("rgm", jobB, attemptB, "b", "rgm-results", DEADLINE, WorkQueue.SEARCH));
    assertThat(accepted.replay()).isFalse();
    assertThat(
            queue
                .accept(
                    new Submission(
                        "rgm", jobB, attemptB, "b", "rgm-results", DEADLINE, WorkQueue.SEARCH))
                .replay())
        .isTrue();
  }
}
