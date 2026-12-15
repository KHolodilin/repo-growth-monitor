package com.kholodilin.collector.util;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Earliest legal GitHub send after a known primary limit (TZ §6.3 / U13). Uses max(reset+margin,
 * now+retryAfter) and never lets jitter shorten the ban.
 */
public final class GitHubBanWindow {
  private GitHubBanWindow() {}

  /**
   * @param resetAt GitHub X-RateLimit-Reset (or equivalent); null if unknown
   * @param retryAfter Retry-After duration; null if absent
   * @param margin safety margin after reset (TZ example uses 2s)
   * @param observedAt moment the limit response was observed
   */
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

  /** Jitter may only delay further; it never advances earlier than {@link #earliestSend}. */
  public static Instant withJitter(Instant earliest, Duration maxJitter) {
    Objects.requireNonNull(earliest, "earliest");
    Objects.requireNonNull(maxJitter, "maxJitter");
    if (maxJitter.isNegative()) {
      throw new IllegalArgumentException("maxJitter must not be negative");
    }
    if (maxJitter.isZero()) {
      return earliest;
    }
    long millis = maxJitter.toMillis();
    long extra = ThreadLocalRandom.current().nextLong(millis + 1);
    return earliest.plusMillis(extra);
  }

  /** Parses epoch-seconds or epoch-millis rate-limit reset headers. */
  public static Instant parseResetHeader(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      long value = Long.parseLong(raw.trim());
      if (value > 10_000_000_000L) {
        return Instant.ofEpochMilli(value);
      }
      return Instant.ofEpochSecond(value);
    } catch (NumberFormatException bad) {
      return null;
    }
  }
}
