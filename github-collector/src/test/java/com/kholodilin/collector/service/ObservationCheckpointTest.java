package com.kholodilin.collector.service;

import static org.assertj.core.api.Assertions.*;

import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.PayloadTooLarge;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.repository.InMemoryObservationStore;
import com.kholodilin.collector.repository.ObservationStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ObservationCheckpointTest {
  JsonMapper json = JsonMapper.builder().build();
  AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-06-01T12:00:00Z"));
  Clock clock =
      new Clock() {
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
          return now.get();
        }
      };
  ObservationStore store = new InMemoryObservationStore(1024, clock);
  ObservationCheckpoint checkpoint = new ObservationCheckpoint(store, json);
  CollectionContext context = new CollectionContext("rgm", 7);

  private static RepositoryObservation observation(long stars) {
    return new RepositoryObservation(
        "1", "n", "o/n", null, false, "public", "main", "Java", false, false, stars, null, 0L, 0L,
        null, null, null, null, null, List.of(), null, null);
  }

  @Test
  void reusesStoredObservationWithoutCallingLoader() {
    AtomicInteger loads = new AtomicInteger();
    RepositoryObservation first =
        checkpoint.get(
            context,
            "repository",
            RepositoryObservation.class,
            () -> {
              loads.incrementAndGet();
              return observation(0);
            });
    RepositoryObservation second =
        checkpoint.get(
            context,
            "repository",
            RepositoryObservation.class,
            () -> {
              loads.incrementAndGet();
              return observation(9);
            });

    assertThat(first.stars()).isZero();
    assertThat(second.stars()).isZero();
    assertThat(loads.get()).isEqualTo(1);
    assertThat(store.find(7, "repository")).isPresent();
  }

  @Test
  void persistsNewTypedObservation() {
    checkpoint.get(context, "repository", RepositoryObservation.class, () -> observation(0));
    assertThat(store.find(7, "repository")).isPresent();
    assertThat(store.find(7, "repository").orElseThrow()).contains("\"stars\":0");
    assertThat(store.find(8, "repository")).isEmpty();
  }

  @Test
  void invalidationForcesAFreshLoad() {
    AtomicInteger loads = new AtomicInteger();
    checkpoint.get(
        context,
        "repository",
        RepositoryObservation.class,
        () -> {
          loads.incrementAndGet();
          return observation(0);
        });
    checkpoint.invalidate(context, "repository");
    RepositoryObservation refreshed =
        checkpoint.get(
            context,
            "repository",
            RepositoryObservation.class,
            () -> {
              loads.incrementAndGet();
              return observation(3);
            });

    assertThat(refreshed.stars()).isEqualTo(3);
    assertThat(loads.get()).isEqualTo(2);
  }

  @Test
  void firstObservedStaysStableAcrossKeysAndResetsWhenEmpty() {
    checkpoint.get(context, "repository", RepositoryObservation.class, () -> observation(0));
    Instant first = checkpoint.observedAt(context);
    now.set(first.plus(Duration.ofSeconds(5)));
    checkpoint.get(context, "readme", Boolean.class, () -> Boolean.TRUE);

    assertThat(checkpoint.observedAt(context)).isEqualTo(first);
    checkpoint.invalidate(context, "repository");
    checkpoint.invalidate(context, "readme");
    assertThat(checkpoint.observedAt(context)).isEqualTo(now.get());
    assertThat(checkpoint.observedAt(context)).isAfter(first);
  }

  @Test
  void checkpointByteLimitIsPreserved() {
    var tight = new ObservationCheckpoint(new InMemoryObservationStore(256, clock), json);
    tight.get(context, "big", String.class, () -> "x".repeat(200));

    assertThatThrownBy(() -> tight.get(context, "more", String.class, () -> "y".repeat(100)))
        .isInstanceOf(PayloadTooLarge.class);
  }

  @Test
  void partialCollectionReusesEarlierCheckpointsOnRetry() {
    AtomicInteger repositoryLoads = new AtomicInteger();
    AtomicInteger readmeLoads = new AtomicInteger();

    checkpoint.get(
        context,
        "repository",
        RepositoryObservation.class,
        () -> {
          repositoryLoads.incrementAndGet();
          return observation(0);
        });
    assertThatThrownBy(() ->
            checkpoint.get(
                context,
                "readme",
                String.class,
                () -> {
                  readmeLoads.incrementAndGet();
                  throw new RuntimeException("transient");
                }))
        .hasMessageContaining("transient");

    checkpoint.get(
        context,
        "repository",
        RepositoryObservation.class,
        () -> {
          repositoryLoads.incrementAndGet();
          return observation(9);
        });
    String readme =
        checkpoint.get(
            context,
            "readme",
            String.class,
            () -> {
              readmeLoads.incrementAndGet();
              return "README.md";
            });

    assertThat(readme).isEqualTo("README.md");
    assertThat(repositoryLoads.get()).isEqualTo(1);
    assertThat(readmeLoads.get()).isEqualTo(2);
  }

  @Test
  void releaseClearsCheckpointsOnceAfterTerminalSuccess() {
    checkpoint.get(context, "repository", RepositoryObservation.class, () -> observation(1));
    assertThat(store.find(7, "repository")).isPresent();
    checkpoint.release(context);
    assertThat(store.find(7, "repository")).isEmpty();
    checkpoint.release(context);
    assertThat(store.find(7, "repository")).isEmpty();
  }

  @Test
  void progressSurvivesWaitWithoutRelease() {
    checkpoint.get(context, "repository", RepositoryObservation.class, () -> observation(2));
    now.set(now.get().plus(Duration.ofMinutes(5)));
    RepositoryObservation reused =
        checkpoint.get(
            context, "repository", RepositoryObservation.class, () -> observation(99));
    assertThat(reused.stars()).isEqualTo(2);
    assertThat(store.find(7, "repository")).isPresent();
  }
}
