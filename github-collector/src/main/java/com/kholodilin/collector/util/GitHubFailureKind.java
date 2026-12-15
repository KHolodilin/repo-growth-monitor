package com.kholodilin.collector.util;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

/**
 * Classifies GitHub HTTP failures for cooldown / retry policy (TZ §6.4 / U17). Permission errors
 * must not freeze the whole subject budget; primary/secondary limits do.
 */
public final class GitHubFailureKind {
  public enum Kind {
    PRIMARY_LIMIT,
    SECONDARY_LIMIT,
    PERMISSION,
    NOT_FOUND,
    AUTH,
    TRANSIENT,
    OTHER
  }

  public record Decision(Kind kind, boolean subjectCooldown, Duration minimumWait) {
    public Decision {
      Objects.requireNonNull(kind);
      Objects.requireNonNull(minimumWait);
      if (minimumWait.isNegative()) {
        throw new IllegalArgumentException("minimumWait must not be negative");
      }
    }
  }

  private GitHubFailureKind() {}

  public static Decision classify(
      int status, String bodySnippet, Instant retryAt, Instant resetAt, Instant observedAt) {
    Objects.requireNonNull(observedAt, "observedAt");
    String body = bodySnippet == null ? "" : bodySnippet.toLowerCase(Locale.ROOT);
    Decision early = classifyIdentity(status);
    if (early != null) {
      return early;
    }
    if (status == 403 && looksLikeSecondary(body, retryAt)) {
      return new Decision(Kind.SECONDARY_LIMIT, true, waitUntil(observedAt, retryAt, 60));
    }
    if (status == 429 || looksLikePrimaryLimit(status, body, resetAt)) {
      return new Decision(Kind.PRIMARY_LIMIT, true, primaryWait(observedAt, retryAt, resetAt));
    }
    if (status == 403) {
      return new Decision(Kind.PERMISSION, false, Duration.ofSeconds(30));
    }
    if (status >= 500) {
      return new Decision(Kind.TRANSIENT, false, Duration.ofSeconds(5));
    }
    return new Decision(Kind.OTHER, false, Duration.ZERO);
  }

  private static Decision classifyIdentity(int status) {
    if (status == 401) {
      return new Decision(Kind.AUTH, false, Duration.ofSeconds(30));
    }
    if (status == 404) {
      return new Decision(Kind.NOT_FOUND, false, Duration.ofSeconds(30));
    }
    return null;
  }

  private static Duration primaryWait(Instant observedAt, Instant retryAt, Instant resetAt) {
    Duration retryAfter =
        retryAt == null || !retryAt.isAfter(observedAt)
            ? null
            : Duration.between(observedAt, retryAt);
    Duration wait =
        Duration.between(
            observedAt,
            GitHubBanWindow.earliestSend(observedAt, resetAt, retryAfter, Duration.ofSeconds(2)));
    return wait.isNegative() ? Duration.ZERO : wait;
  }

  private static Duration waitUntil(Instant observedAt, Instant retryAt, long defaultSeconds) {
    if (retryAt != null && retryAt.isAfter(observedAt)) {
      return Duration.between(observedAt, retryAt);
    }
    return Duration.ofSeconds(defaultSeconds);
  }

  private static boolean looksLikePrimaryLimit(int status, String body, Instant resetAt) {
    if (status != 403) {
      return false;
    }
    if (resetAt != null) {
      return true;
    }
    return body.contains("rate limit") || body.contains("api rate limit exceeded");
  }

  private static boolean looksLikeSecondary(String body, Instant retryAt) {
    if (body.contains("secondary rate limit") || body.contains("abuse detection")) {
      return true;
    }
    // Bare Retry-After on 403 without primary markers is treated as secondary.
    return retryAt != null && !body.contains("api rate limit exceeded");
  }
}
