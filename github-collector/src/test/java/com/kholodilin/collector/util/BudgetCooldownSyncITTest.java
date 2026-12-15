package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

/**
 * IT17-shaped: one node observing secondary {@code 403/429} publishes a cooldown; peers honour the
 * same pause (≥60s default when Retry-After is absent).
 */
class BudgetCooldownSyncITTest {
  private final Clock clock = Clock.fixed(Instant.parse("2026-01-15T12:00:00Z"), ZoneOffset.UTC);
  private final ConcurrentHashMap<String, Instant> sharedCooldown = new ConcurrentHashMap<>();

  @Test
  void secondaryLimitOnOneNodeBlocksPeersUntilCooldown() {
    String identity = "github:user:it17";
    Instant retryHint = Instant.parse("2026-01-15T12:02:30Z");
    Instant local =
        GitHubBanWindow.earliestSend(
            clock.instant(), retryHint, Duration.ofSeconds(90), Duration.ofSeconds(2));
    sharedCooldown.merge(
        identity, local, (a, b) -> a.isAfter(b) ? a : b);

    Instant peerNow = clock.instant();
    Instant peerCooldown = sharedCooldown.get(identity);
    assertThat(peerCooldown).isAfter(peerNow.plusSeconds(59));
    assertThat(peerCooldown).isAfterOrEqualTo(retryHint);

    Instant withoutHint =
        GitHubBanWindow.earliestSend(
            clock.instant(), clock.instant().plusSeconds(60), null, Duration.ofSeconds(2));
    assertThat(withoutHint).isEqualTo(Instant.parse("2026-01-15T12:01:02Z"));
    sharedCooldown.merge(
        identity, withoutHint, (a, b) -> a.isAfter(b) ? a : b);
    assertThat(sharedCooldown.get(identity)).isAfter(peerNow.plusSeconds(59));
  }
}