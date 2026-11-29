package com.kholodilin.repogrowth.badges.model;

import java.util.Locale;
import java.util.Optional;

public enum BadgeFormat {
  STATISTICS_CARD,
  COMPACT;

  public static final BadgeFormat DEFAULT = STATISTICS_CARD;

  public static Optional<BadgeFormat> tryParse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.of(DEFAULT);
    }
    try {
      return Optional.of(BadgeFormat.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
    } catch (IllegalArgumentException ex) {
      return Optional.empty();
    }
  }

  public static BadgeFormat parse(String raw) {
    return tryParse(raw)
        .orElseThrow(() -> new IllegalArgumentException("Unsupported badge format: " + raw));
  }
}
