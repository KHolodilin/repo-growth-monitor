package com.kholodilin.collector.util;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Maps GitHub HTTP statuses into a cooldown instant for the collector-owned budget. A permission
 * 403 and a 404 do not freeze a neighboring allowed operation.
 */
public final class GitHubBudgetCooldownPolicy {

  public enum LimitScope {
    NONE,
    PRIMARY,
    SECONDARY
  }

  private GitHubBudgetCooldownPolicy() {}

  public static Instant cooldownFor(int status, Instant retryAt, Clock clock) {
    return cooldownFor(status, null, null, retryAt, clock);
  }

  public static Instant cooldownFor(int status, Instant resetAt, Instant retryAt, Clock clock) {
    return cooldownFor(status, null, resetAt, retryAt, clock);
  }

  public static Instant cooldownFor(
      int status, Long remaining, Instant resetAt, Instant retryAt, Clock clock) {
    Instant now = clock.instant();
    return switch (scope(status, remaining, retryAt)) {
      case PRIMARY -> primary(now, resetAt, retryAt);
      case SECONDARY -> secondary(now, retryAt);
      case NONE -> passthrough(status, retryAt);
    };
  }

  public static LimitScope scope(int status, Long remaining, Instant retryAt) {
    if (status == 429) {
      return LimitScope.PRIMARY;
    }
    if (status != 403) {
      return LimitScope.NONE;
    }
    if (remaining != null && remaining == 0) {
      return LimitScope.PRIMARY;
    }
    if (retryAt != null) {
      return LimitScope.SECONDARY;
    }
    return LimitScope.NONE;
  }

  public static Duration retryAfterDuration(Instant observedAt, Instant retryAt) {
    if (retryAt == null || !retryAt.isAfter(observedAt)) {
      return null;
    }
    return Duration.between(observedAt, retryAt);
  }

  private static Instant primary(Instant now, Instant resetAt, Instant retryAt) {
    if (resetAt == null && retryAt == null) {
      return now.plusSeconds(60);
    }
    Duration retryAfter = retryAfterDuration(now, retryAt);
    return GitHubBanWindow.earliestSend(now, resetAt, retryAfter, Duration.ofSeconds(2));
  }

  private static Instant secondary(Instant now, Instant retryAt) {
    if (retryAt != null && retryAt.isAfter(now)) {
      return retryAt;
    }
    return now.plusSeconds(60);
  }

  private static Instant passthrough(int status, Instant retryAt) {
    if (status == 401 || status == 403 || status == 404 || status == 200) {
      return null;
    }
    return retryAt;
  }
}
