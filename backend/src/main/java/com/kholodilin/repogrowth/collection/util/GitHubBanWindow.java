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
    Instant fromRetry = retryDeadline(observedAt, retryAfter);
    return laterOrDefault(
        fromReset, fromRetry, observedAt.plus(Duration.ofSeconds(60)).plus(margin));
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

  private static Instant retryDeadline(Instant observedAt, Duration retryAfter) {
    if (retryAfter == null || retryAfter.isNegative() || retryAfter.isZero()) {
      return null;
    }
    return observedAt.plus(retryAfter);
  }

  private static Instant laterOrDefault(Instant left, Instant right, Instant fallback) {
    if (left == null && right == null) {
      return fallback;
    }
    if (left == null) {
      return right;
    }
    if (right == null) {
      return left;
    }
    return left.isAfter(right) ? left : right;
  }
}
