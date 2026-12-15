package com.kholodilin.repogrowth.collection.util;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Maps collector-reported GitHub HTTP statuses into a cooldown instant for the shared budget (TZ
 * §6.3 / §6.4).
 */
public final class GitHubBudgetCooldownPolicy {

  private GitHubBudgetCooldownPolicy() {}

  /**
   * @param status HTTP status from the GitHub call that consumed the permit
   * @param retryAt optional Retry-After / rate-limit reset already decided by the caller
   * @return cooldown instant to apply, or null when no cooldown is required
   */
  public static Instant cooldownFor(int status, Instant retryAt, Clock clock) {
    return cooldownFor(status, null, retryAt, clock);
  }

  /**
   * Primary limits honour max(reset+margin, retryAfter). Permission 403/404 stay short and
   * operation-local.
   */
  public static Instant cooldownFor(int status, Instant resetAt, Instant retryAt, Clock clock) {
    Instant now = clock.instant();
    if (status == 401 || status == 404) {
      return now.plusSeconds(30);
    }
    if (status == 403 || status == 429) {
      if (resetAt == null && retryAt == null) {
        return now.plusSeconds(60);
      }
      return GitHubBanWindow.cooldownUntil(now, resetAt, retryAt, GitHubBanWindow.DEFAULT_MARGIN);
    }
    return retryAt;
  }

  /** Duration form of Retry-After for ban-window math. */
  public static Duration retryAfterDuration(Instant observedAt, Instant retryAt) {
    if (retryAt == null || !retryAt.isAfter(observedAt)) {
      return null;
    }
    return Duration.between(observedAt, retryAt);
  }
}
