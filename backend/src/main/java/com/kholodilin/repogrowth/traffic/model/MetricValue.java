package com.kholodilin.repogrowth.traffic.model;

/** Traffic KPI value with optional coverage for current and previous windows. */
public record MetricValue(
    Long value, Double growthPercent, TrafficCoverage coverage, TrafficCoverage previousCoverage) {
  public MetricValue(long value, Double growthPercent) {
    this(value, growthPercent, null, null);
  }
}
