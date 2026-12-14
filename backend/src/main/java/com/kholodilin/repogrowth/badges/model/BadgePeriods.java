package com.kholodilin.repogrowth.badges.model;

import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Badge period subset: 7d / 30d / 90d / 1y / all. Product default is 30d. */
public final class BadgePeriods {
  public static final Period DEFAULT = Period.D30;
  public static final Set<Period> ALLOWED =
      EnumSet.of(Period.D7, Period.D30, Period.D90, Period.Y1, Period.ALL);

  private BadgePeriods() {}

  public static Optional<Period> tryParse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.of(DEFAULT);
    }
    Optional<Period> parsed = Period.tryParse(raw.trim().toLowerCase(Locale.ROOT));
    if (parsed.isEmpty() || !ALLOWED.contains(parsed.get())) {
      return Optional.empty();
    }
    return parsed;
  }

  public static Period parse(String raw) {
    return tryParse(raw)
        .orElseThrow(() -> new IllegalArgumentException("Unsupported badge period: " + raw));
  }

  public static String wire(Period period) {
    if (period == null || !ALLOWED.contains(period)) {
      throw new IllegalArgumentException("Unsupported badge period: " + period);
    }
    return period.wire();
  }
}
