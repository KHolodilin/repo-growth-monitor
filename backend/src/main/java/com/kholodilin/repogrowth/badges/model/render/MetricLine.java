package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import java.util.List;

public record MetricLine(
    BadgeMetric metric,
    String label,
    Long value,
    Long change,
    boolean valueMissing,
    boolean showPeriod,
    String periodWire,
    List<ChartPoint> sparkline) {

  public MetricLine {
    sparkline = sparkline == null ? List.of() : List.copyOf(sparkline);
  }

  public static MetricLine of(
      BadgeMetric metric, Long value, Long change, boolean showPeriod, String periodWire) {
    return new MetricLine(
        metric, metric.label(), value, change, value == null, showPeriod, periodWire, List.of());
  }

  public static MetricLine withSparkline(
      BadgeMetric metric,
      Long value,
      Long change,
      boolean showPeriod,
      String periodWire,
      List<ChartPoint> sparkline) {
    return new MetricLine(
        metric, metric.label(), value, change, value == null, showPeriod, periodWire, sparkline);
  }
}
