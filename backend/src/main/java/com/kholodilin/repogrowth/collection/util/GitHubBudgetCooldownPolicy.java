package com.kholodilin.repogrowth.collection.util;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Maps collector-reported GitHub HTTP statuses into a cooldown instant for the shared budget (TZ
 * §6.3 / §6.4). A permission 403 and a 404 do not freeze a neighboring allowed operation. A primary
 * exhaustion stays on the reporting resource. A confirmed secondary limit is identity-wide.
 */
public final class GitHubBudgetCooldownPolicy {

  public enum LimitScope {
    NONE,
    PRIMARY,
    SECONDARY
  }

  private GitHubBudgetCooldownPolicy() {}

  /**
   * @param status HTTP status from the GitHub call that consumed the permit
   * @param retryAt optional Retry-After / rate-limit reset already decided by the caller
   * @return cooldown instant to apply, or null when no cooldown is required
   */
  public static Instant cooldownFor(int status, Instant retryAt, Clock clock) {
    return cooldownFor(status, null, null, retryAt, clock);
  }

  /**
   * Primary limits honour max(reset+margin, retryAfter). Callers that know the remaining quota
   * should use {@link #cooldownFor(int, Long, Instant, Instant, Clock)}.
   */
  public static Instant cooldownFor(int status, Instant resetAt, Instant retryAt, Clock clock) {
    return cooldownFor(status, null, resetAt, retryAt, clock);
  }

  /**
   * Subject cooldown. {@code remaining > 0} on 403 is a permission denial. A 403 with no remaining
   * and no Retry-After is also not a quota ban, even when GitHub attached a reset header. 404 and
   * 401 never become a subject cooldown.
   */
  public static Instant cooldownFor(
      int status, Long remaining, Instant resetAt, Instant retryAt, Clock clock) {
    Instant now = clock.instant();
    return switch (scope(status, remaining, retryAt)) {
      case PRIMARY -> primary(now, resetAt, retryAt);
      case SECONDARY -> secondary(now, retryAt);
      case NONE -> passthrough(status, retryAt);
    };
  }

  /**
   * Primary quota stays on the reporting resource. Secondary is a confirmed shared ban. Permission
   * 403, 404 and 401 are {@link LimitScope#NONE}.
   */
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

  /** Duration form of Retry-After for ban-window math. */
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
    return GitHubBanWindow.cooldownUntil(now, resetAt, retryAt, GitHubBanWindow.DEFAULT_MARGIN);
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
