package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import java.util.ArrayList;
import java.util.List;

/** Shared request-field parsing for typed badge config builders. */
public final class BadgeConfigParsing {
  private BadgeConfigParsing() {}

  public static BadgeFormat format(String format) {
    return format == null || format.isBlank() ? BadgeFormat.DEFAULT : BadgeFormat.parse(format);
  }

  public static List<BadgeMetric> metrics(List<String> metrics) {
    if (metrics == null) {
      return List.of();
    }
    List<BadgeMetric> out = new ArrayList<>();
    for (String metric : metrics) {
      out.add(BadgeMetric.parse(metric));
    }
    return out;
  }

  public static BadgeMetric firstMetricOr(List<String> metrics, BadgeMetric fallback) {
    if (metrics == null || metrics.isEmpty()) {
      return fallback;
    }
    return BadgeMetric.parse(metrics.getFirst());
  }
}
