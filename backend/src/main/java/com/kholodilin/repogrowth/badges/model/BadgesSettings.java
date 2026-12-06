package com.kholodilin.repogrowth.badges.model;

import java.time.Duration;

/** Runtime badges settings mapped from configuration properties. */
public record BadgesSettings(
    String baseUrlOverride,
    int rateLimitPerMinute,
    Duration cacheTtl,
    int maxSvgBytes,
    int analyticsRetentionDays) {

  public BadgesSettings {
    if (rateLimitPerMinute <= 0) {
      throw new IllegalArgumentException("rateLimitPerMinute must be positive");
    }
    if (cacheTtl == null || cacheTtl.isNegative() || cacheTtl.isZero()) {
      throw new IllegalArgumentException("cacheTtl must be positive");
    }
    if (maxSvgBytes <= 0) {
      throw new IllegalArgumentException("maxSvgBytes must be positive");
    }
    if (analyticsRetentionDays <= 0) {
      throw new IllegalArgumentException("analyticsRetentionDays must be positive");
    }
    if (baseUrlOverride != null && baseUrlOverride.isBlank()) {
      baseUrlOverride = null;
    }
  }
}
