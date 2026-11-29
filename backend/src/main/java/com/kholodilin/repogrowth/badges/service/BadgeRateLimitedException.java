package com.kholodilin.repogrowth.badges.service;

/** Raised when a public badge endpoint exceeds the configured rate limit. */
public class BadgeRateLimitedException extends RuntimeException {
  private final long retryAfterSeconds;

  public BadgeRateLimitedException(long retryAfterSeconds) {
    super("Rate limit exceeded");
    this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
  }

  public long retryAfterSeconds() {
    return retryAfterSeconds;
  }
}
