package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Validates metric lists against badge format limits and allowed sets. */
public final class BadgeMetricsConfigValidator {
  private BadgeMetricsConfigValidator() {}

  public static void validate(
      List<BadgeMetric> metrics, Set<BadgeMetric> allowed, BadgeFormat format) {
    requireNonEmpty(metrics);
    requireWithinFormatLimit(metrics, format);
    requireAllowedUnique(metrics, allowed);
  }

  private static void requireNonEmpty(List<BadgeMetric> metrics) {
    if (metrics == null || metrics.isEmpty()) {
      throw ApiException.validation("At least one metric is required");
    }
  }

  private static void requireWithinFormatLimit(List<BadgeMetric> metrics, BadgeFormat format) {
    if (format == BadgeFormat.COMPACT && metrics.size() > 6) {
      throw ApiException.validation("Compact badge supports at most 6 metrics");
    }
    // Profile offers 10 (stats + profile extras + traffic); repository offers 8.
    if (format == BadgeFormat.STATISTICS_CARD && metrics.size() > 10) {
      throw ApiException.validation("Statistics card supports at most 10 metrics");
    }
  }

  private static void requireAllowedUnique(List<BadgeMetric> metrics, Set<BadgeMetric> allowed) {
    Set<BadgeMetric> seen = EnumSet.noneOf(BadgeMetric.class);
    for (BadgeMetric metric : metrics) {
      if (!allowed.contains(metric)) {
        throw ApiException.validation("Metric not allowed: " + metric);
      }
      if (!seen.add(metric)) {
        throw ApiException.validation("Duplicate metric: " + metric);
      }
    }
  }
}
