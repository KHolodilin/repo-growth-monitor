package com.kholodilin.repogrowth.badges.model;

import java.util.Locale;
import java.util.Optional;

public enum BadgeType {
  PROFILE,
  REPOSITORY,
  PORTFOLIO_GROWTH,
  TOP_REPOSITORIES,
  VIEW_COUNTER,
  MOST_USED_LANGUAGES;

  public static Optional<BadgeType> tryParse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    try {
      return Optional.of(BadgeType.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
    } catch (IllegalArgumentException ex) {
      return Optional.empty();
    }
  }

  public static BadgeType parse(String raw) {
    return tryParse(raw)
        .orElseThrow(() -> new IllegalArgumentException("Unsupported badge type: " + raw));
  }
}
