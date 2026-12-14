package com.kholodilin.repogrowth.badges.util.render;

import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.Locale;

/** Human-readable badge period labels shared by render helpers. */
public final class BadgePeriodLabels {
  private BadgePeriodLabels() {}

  public static String periodLabel(Period period) {
    return switch (period) {
      case D7 -> "Last 7 days";
      case D30 -> "Last 30 days";
      case D90 -> "Last 90 days";
      case Y1 -> "Last year";
      case ALL -> "All time";
      default -> BadgePeriods.wire(period);
    };
  }

  public static String periodLabelFromWire(String wire) {
    if (wire == null || wire.isBlank()) {
      return "";
    }
    return switch (wire.trim().toLowerCase(Locale.ROOT)) {
      case "7d" -> "Last 7 days";
      case "30d" -> "Last 30 days";
      case "90d" -> "Last 90 days";
      case "1y" -> "Last year";
      case "all" -> "All time";
      default -> wire;
    };
  }
}
