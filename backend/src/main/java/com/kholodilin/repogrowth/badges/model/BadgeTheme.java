package com.kholodilin.repogrowth.badges.model;

import java.util.Locale;
import java.util.Optional;

public enum BadgeTheme {
  LIGHT,
  DARK,
  AUTO;

  public static final BadgeTheme DEFAULT = LIGHT;

  public static Optional<BadgeTheme> tryParse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.of(DEFAULT);
    }
    try {
      return Optional.of(BadgeTheme.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
    } catch (IllegalArgumentException ex) {
      return Optional.empty();
    }
  }

  public static BadgeTheme parse(String raw) {
    return tryParse(raw)
        .orElseThrow(() -> new IllegalArgumentException("Unsupported badge theme: " + raw));
  }

  /** Concrete palette used when rendering; AUTO defaults to LIGHT for the SVG itself. */
  public BadgeTheme renderTheme() {
    return this == AUTO ? LIGHT : this;
  }
}
