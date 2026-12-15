package com.kholodilin.repogrowth.collection.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class GitHubBudgetCooldownPolicyTest {

  private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

  @Test
  void cooldownForRateLimitAuthAndPassthrough() {
    Instant retry = Instant.parse("2026-01-01T00:05:00Z");
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(429, null, clock))
        .isEqualTo(Instant.parse("2026-01-01T00:01:00Z"));
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(403, null, clock))
        .isEqualTo(Instant.parse("2026-01-01T00:01:00Z"));
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(429, retry, clock)).isEqualTo(retry);
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(401, null, clock))
        .isEqualTo(Instant.parse("2026-01-01T00:00:30Z"));
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(404, retry, clock))
        .isEqualTo(Instant.parse("2026-01-01T00:00:30Z"));
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(200, null, clock)).isNull();
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(500, retry, clock)).isEqualTo(retry);
  }

  @Test
  void primaryLimitUsesMaxOfResetMarginAndRetryAfter() {
    Instant reset = Instant.parse("2026-01-01T00:01:00Z");
    Instant retry90 = Instant.parse("2026-01-01T00:01:30Z");
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(429, reset, retry90, clock))
        .isEqualTo(Instant.parse("2026-01-01T00:01:30Z"));
    Instant retry10 = Instant.parse("2026-01-01T00:00:10Z");
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(429, reset, retry10, clock))
        .isEqualTo(Instant.parse("2026-01-01T00:01:02Z"));
  }
}
