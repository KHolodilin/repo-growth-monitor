package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class GitHubBudgetCooldownPolicyTest {
  private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

  @Test
  void primarySecondaryAndNoneScopes() {
    Instant retry = Instant.parse("2026-01-01T00:01:00Z");
    assertThat(GitHubBudgetCooldownPolicy.scope(429, null, null))
        .isEqualTo(GitHubBudgetCooldownPolicy.LimitScope.PRIMARY);
    assertThat(GitHubBudgetCooldownPolicy.scope(403, 0L, null))
        .isEqualTo(GitHubBudgetCooldownPolicy.LimitScope.PRIMARY);
    assertThat(GitHubBudgetCooldownPolicy.scope(403, 12L, retry))
        .isEqualTo(GitHubBudgetCooldownPolicy.LimitScope.SECONDARY);
    assertThat(GitHubBudgetCooldownPolicy.scope(404, null, retry))
        .isEqualTo(GitHubBudgetCooldownPolicy.LimitScope.NONE);
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(200, null, clock)).isNull();
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(429, null, clock))
        .isEqualTo(Instant.parse("2026-01-01T00:01:00Z"));
    assertThat(GitHubBudgetCooldownPolicy.retryAfterDuration(clock.instant(), retry))
        .isEqualTo(java.time.Duration.ofMinutes(1));
  }

  @Test
  void primaryHonorsResetAndRetryAfter() {
    Instant reset = Instant.parse("2026-01-01T00:02:00Z");
    Instant retry = Instant.parse("2026-01-01T00:00:30Z");
    Instant cooldown = GitHubBudgetCooldownPolicy.cooldownFor(429, null, reset, retry, clock);
    assertThat(cooldown).isAfter(Instant.parse("2026-01-01T00:00:30Z"));
  }

  @Test
  void secondaryUsesRetryAtOrDefaultMinute() {
    Instant retry = Instant.parse("2026-01-01T00:00:45Z");
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(403, 5L, null, retry, clock))
        .isEqualTo(retry);
    Instant stale = Instant.parse("2025-12-31T23:59:00Z");
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(403, 5L, null, stale, clock))
        .isEqualTo(Instant.parse("2026-01-01T00:01:00Z"));
  }

  @Test
  void passthroughStatusesStayOutOfCooldown() {
    Instant retry = Instant.parse("2026-01-01T00:05:00Z");
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(401, null, null, retry, clock)).isNull();
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(403, 12L, null, null, clock)).isNull();
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(404, null, null, retry, clock)).isNull();
    assertThat(GitHubBudgetCooldownPolicy.cooldownFor(502, null, null, retry, clock))
        .isEqualTo(retry);
  }
}
