package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryObservation.OwnerObservation;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** U23 — REST vs GraphQL stars/forks/watchers; null watchers ≠ 0. */
class RepositoryMetricParityTest {

  @Test
  void matchingCountersPass() {
    var rest = sample(10, 3L, 2, 1);
    var gql = sample(10, 3L, 2, 99);
    assertThat(RepositoryMetricParity.starsForksWatchersMatch(rest, gql)).isTrue();
    assertThat(RepositoryMetricParity.compare(rest, gql).openIssuesNote()).isTrue();
  }

  @Test
  void nullWatchersDoNotEqualZero() {
    var rest = sample(1, null, 0, 0);
    var gql = sample(1, 0L, 0, 0);
    assertThat(RepositoryMetricParity.starsForksWatchersMatch(rest, gql)).isFalse();
    assertThat(RepositoryMetricParity.compare(rest, gql).watchers()).isFalse();
  }

  @Test
  void bothNullWatchersMatch() {
    var rest = sample(5, null, 1, 0);
    var gql = sample(5, null, 1, 0);
    assertThat(RepositoryMetricParity.starsForksWatchersMatch(rest, gql)).isTrue();
  }

  @Test
  void starMismatchFails() {
    assertThat(
            RepositoryMetricParity.starsForksWatchersMatch(
                sample(1, 1L, 1, 0), sample(2, 1L, 1, 0)))
        .isFalse();
  }

  private static RepositoryObservation sample(
      long stars, Long watchers, long forks, long openIssues) {
    Instant t = Instant.parse("2026-01-01T00:00:00Z");
    return new RepositoryObservation(
        "1",
        "r",
        "o/r",
        null,
        false,
        "public",
        "main",
        "Java",
        false,
        false,
        stars,
        watchers,
        forks,
        openIssues,
        "https://example.test",
        t,
        t,
        t,
        new OwnerObservation("9", "o", "User", null, null),
        List.of(),
        null,
        null);
  }
}
