package com.kholodilin.repogrowth.badges.model;

import java.time.Duration;

/** Runtime settings for the Most used languages badge. */
public record LanguagesBadgeSettings(Duration staleAfter) {
  public static final Duration DEFAULT_STALE_AFTER = Duration.ofHours(48);

  public LanguagesBadgeSettings {
    if (staleAfter == null || staleAfter.isNegative() || staleAfter.isZero()) {
      throw new IllegalArgumentException("staleAfter must be positive");
    }
  }
}
