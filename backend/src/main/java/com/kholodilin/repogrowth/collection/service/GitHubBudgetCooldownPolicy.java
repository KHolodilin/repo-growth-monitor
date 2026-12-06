package com.kholodilin.repogrowth.collection.service;

import java.time.Clock;
import java.time.Instant;

/** Maps collector-reported GitHub HTTP statuses into a cooldown instant for the shared budget. */
public final class GitHubBudgetCooldownPolicy {

  private GitHubBudgetCooldownPolicy() {}

  /**
   * @param status HTTP status from the GitHub call that consumed the permit
   * @param retryAt optional Retry-After / rate-limit reset already decided by the caller
   * @return cooldown instant to apply, or null when no cooldown is required
   */
  public static Instant cooldownFor(int status, Instant retryAt, Clock clock) {
    Instant cooldown = retryAt;
    if ((status == 403 || status == 429) && cooldown == null)
      cooldown = clock.instant().plusSeconds(60);
    if (status == 401 || status == 404) cooldown = clock.instant().plusSeconds(30);
    return cooldown;
  }
}
