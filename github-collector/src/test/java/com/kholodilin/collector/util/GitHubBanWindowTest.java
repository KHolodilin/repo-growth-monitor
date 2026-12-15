package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** U13 — TZ §6.3 numeric examples and header unit safety. */
class GitHubBanWindowTest {

  private static final Instant NOON = Instant.parse("2026-01-15T12:00:00Z");
  private static final Instant RESET = Instant.parse("2026-01-15T12:01:00Z");
  private static final Duration MARGIN = Duration.ofSeconds(2);

  @Test
  void remainingZeroWithRetryAfter90UsesLaterRetryBoundary() {
    Instant earliest = GitHubBanWindow.earliestSend(NOON, RESET, Duration.ofSeconds(90), MARGIN);
    assertThat(earliest).isEqualTo(Instant.parse("2026-01-15T12:01:30Z"));
  }

  @Test
  void remainingZeroWithRetryAfter10UsesResetPlusMargin() {
    Instant earliest = GitHubBanWindow.earliestSend(NOON, RESET, Duration.ofSeconds(10), MARGIN);
    assertThat(earliest).isEqualTo(Instant.parse("2026-01-15T12:01:02Z"));
  }

  @Test
  void jitterNeverShortensBan() {
    Instant earliest = Instant.parse("2026-01-15T12:01:30Z");
    for (int i = 0; i < 50; i++) {
      Instant delayed = GitHubBanWindow.withJitter(earliest, Duration.ofSeconds(5));
      assertThat(delayed).isAfterOrEqualTo(earliest);
      assertThat(delayed).isBeforeOrEqualTo(earliest.plusSeconds(5));
    }
  }

  @Test
  void parseResetAcceptsEpochSecondsAndMillis() {
    assertThat(GitHubBanWindow.parseResetHeader("1736942460"))
        .isEqualTo(Instant.ofEpochSecond(1736942460L));
    assertThat(GitHubBanWindow.parseResetHeader("1736942460000"))
        .isEqualTo(Instant.ofEpochMilli(1736942460000L));
    assertThat(GitHubBanWindow.parseResetHeader("not-a-number")).isNull();
    assertThat(GitHubBanWindow.parseResetHeader("")).isNull();
  }

  @Test
  void missingResetAndRetryFallsBackConservatively() {
    Instant earliest = GitHubBanWindow.earliestSend(NOON, null, null, MARGIN);
    assertThat(earliest).isEqualTo(NOON.plusSeconds(60).plus(MARGIN));
  }

  @Test
  void negativeMarginRejected() {
    assertThatThrownBy(() ->
            GitHubBanWindow.earliestSend(
                NOON, RESET, Duration.ofSeconds(1), Duration.ofSeconds(-1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void resetOnlyAndRetryOnlyBranches() {
    assertThat(GitHubBanWindow.earliestSend(NOON, RESET, null, MARGIN))
        .isEqualTo(Instant.parse("2026-01-15T12:01:02Z"));
    assertThat(GitHubBanWindow.earliestSend(NOON, null, Duration.ofSeconds(45), MARGIN))
        .isEqualTo(Instant.parse("2026-01-15T12:00:45Z"));
    assertThat(GitHubBanWindow.earliestSend(NOON, RESET, Duration.ZERO, MARGIN))
        .isEqualTo(Instant.parse("2026-01-15T12:01:02Z"));
  }

  @Test
  void zeroJitterAndNegativeJitter() {
    Instant earliest = Instant.parse("2026-01-15T12:01:30Z");
    assertThat(GitHubBanWindow.withJitter(earliest, Duration.ZERO)).isEqualTo(earliest);
    assertThatThrownBy(() -> GitHubBanWindow.withJitter(earliest, Duration.ofSeconds(-1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void parseResetNull() {
    assertThat(GitHubBanWindow.parseResetHeader(null)).isNull();
  }
}
