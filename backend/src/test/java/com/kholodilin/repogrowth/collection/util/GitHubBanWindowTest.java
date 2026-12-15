package com.kholodilin.repogrowth.collection.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** U13 (backend) — TZ §6.3 control examples. */
class GitHubBanWindowTest {

  @Test
  void controlExampleRetryAfter90() {
    Instant noon = Instant.parse("2026-01-15T12:00:00Z");
    Instant reset = Instant.parse("2026-01-15T12:01:00Z");
    assertThat(
            GitHubBanWindow.earliestSend(
                noon, reset, Duration.ofSeconds(90), GitHubBanWindow.DEFAULT_MARGIN))
        .isEqualTo(Instant.parse("2026-01-15T12:01:30Z"));
  }

  @Test
  void controlExampleRetryAfter10() {
    Instant noon = Instant.parse("2026-01-15T12:00:00Z");
    Instant reset = Instant.parse("2026-01-15T12:01:00Z");
    assertThat(
            GitHubBanWindow.earliestSend(
                noon, reset, Duration.ofSeconds(10), GitHubBanWindow.DEFAULT_MARGIN))
        .isEqualTo(Instant.parse("2026-01-15T12:01:02Z"));
  }
}
