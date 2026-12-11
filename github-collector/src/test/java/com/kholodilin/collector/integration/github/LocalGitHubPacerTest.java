package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.*;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.kholodilin.collector.model.PacingSettings;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class LocalGitHubPacerTest {
  @Test
  void limitsBurstAndConcurrencyAndPermitCloseIsIdempotent() {
    var gate =
        new LocalGitHubPacer(
            Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterAccess(Duration.ofHours(1))
                .build(),
            new PacingSettings(
                1,
                Duration.ofMillis(1200),
                Duration.ofMillis(3000),
                Duration.ofMillis(1200),
                10_000L,
                Duration.ofHours(1)));
    var first = gate.tryAcquire("principal", "core").orElseThrow();
    assertThat(gate.tryAcquire("other", "search")).isEmpty();
    first.close();
    first.close();
    assertThat(gate.tryAcquire("principal", "core")).isEmpty();
    var other = gate.tryAcquire("other", "search").orElseThrow();
    assertThat(gate.tryAcquire("third", "core")).isEmpty();
    other.close();
  }

  @Test
  void burstCapacityMatchesConcurrencySoParallelCollectDoesNotStarve() {
    var gate =
        new LocalGitHubPacer(
            Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterAccess(Duration.ofHours(1))
                .build(),
            new PacingSettings(
                4,
                Duration.ofMillis(60_000),
                Duration.ofMillis(60_000),
                Duration.ofMillis(60_000),
                10_000L,
                Duration.ofHours(1)));
    var held =
        java.util.stream.IntStream.range(0, 4)
            .mapToObj(i -> gate.tryAcquire("principal", "core"))
            .toList();
    assertThat(held).allMatch(java.util.Optional::isPresent);
    assertThat(gate.tryAcquire("principal", "core")).isEmpty();
    held.forEach(permit -> permit.orElseThrow().close());
  }
}
