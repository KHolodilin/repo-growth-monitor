package com.kholodilin.repogrowth.collection.util;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Earliest legal GitHub send after a known primary limit (TZ §6.3 / U13). Uses max(reset+margin,
 * now+retryAfter).
 */
public final class GitHubBanWindow {
  public static final Duration DEFAULT_MARGIN = Duration.ofSeconds(2);

  private GitHubBanWindow() {}

  public static Instant earliestSend(
      Instant observedAt, Instant resetAt, Duration retryAfter, Duration margin) {
    Objects.requireNonNull(observedAt, "observedAt");
    Objects.requireNonNull(margin, "margin");
    if (margin.isNegative()) {
      throw new IllegalArgumentException("margin must not be negative");
    }
    Instant fromReset = resetAt == null ? null : resetAt.plus(margin);
    Instant fromRetry =
        retryAfter == null || retryAfter.isNegative() || retryAfter.isZero()
            ? null
            : observedAt.plus(retryAfter);
    if (fromReset == null && fromRetry == null) {
      return observedAt.plus(Duration.ofSeconds(60)).plus(margin);
    }
    if (fromReset == null) {
      return fromRetry;
    }
    if (fromRetry == null) {
      return fromReset;
    }
    return fromReset.isAfter(fromRetry) ? fromReset : fromRetry;
  }

  /** Combines reset + Retry-After into the cooldown instant applied on the shared budget. */
  public static Instant cooldownUntil(
      Instant observedAt, Instant resetAt, Instant retryAt, Duration margin) {
    Duration retryAfter =
        retryAt == null || !retryAt.isAfter(observedAt)
            ? null
            : Duration.between(observedAt, retryAt);
    return earliestSend(observedAt, resetAt, retryAfter, margin);
  }
}
