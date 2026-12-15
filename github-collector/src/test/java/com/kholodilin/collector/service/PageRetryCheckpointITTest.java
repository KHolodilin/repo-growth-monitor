package com.kholodilin.collector.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.repository.InMemoryObservationStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT23-shaped: checkpoints keep finished pages across a retry; terminal release clears bytes for
 * the job.
 */
class PageRetryCheckpointITTest {
  private final JsonMapper json = JsonMapper.builder().build();
  private final Clock clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);

  private static RepositoryObservation observation(long stars) {
    return new RepositoryObservation(
        "1",
        "repo",
        "o/repo",
        null,
        false,
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        stars,
        null,
        0,
        0,
        "https://example",
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        new RepositoryObservation.OwnerObservation("9", "o", "User", null, null),
        List.of(),
        null,
        null);
  }

  @Test
  void partialRetryReusesSavedPagesUntilTerminalRelease() {
    InMemoryObservationStore store = new InMemoryObservationStore(4096, clock);
    ObservationCheckpoint checkpoint = new ObservationCheckpoint(store, json);
    CollectionContext context = new CollectionContext("rgm", 42L);
    AtomicInteger repoLoads = new AtomicInteger();

    checkpoint.get(
        context,
        "repository",
        RepositoryObservation.class,
        () -> {
          repoLoads.incrementAndGet();
          return observation(1);
        });
    assertThatThrownBy(() ->
            checkpoint.get(
                context,
                "readme",
                String.class,
                () -> {
                  throw new RuntimeException("page tear");
                }))
        .isInstanceOf(RuntimeException.class);
    assertThat(repoLoads.get()).isEqualTo(1);

    checkpoint.get(
        context,
        "repository",
        RepositoryObservation.class,
        () -> {
          repoLoads.incrementAndGet();
          return observation(2);
        });
    assertThat(repoLoads.get()).isEqualTo(1);

    checkpoint.release(context);
    assertThat(store.find(42L, "repository")).isEmpty();
  }
}
