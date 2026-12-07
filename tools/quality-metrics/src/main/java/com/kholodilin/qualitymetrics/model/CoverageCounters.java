package com.kholodilin.qualitymetrics.model;

import java.util.Objects;

/** Covered/missed counters with ratio computed from the pair (never averaged percentages). */
public final class CoverageCounters {
  private final long covered;
  private final long missed;
  private final MetricStatus status;
  private final String reason;

  private CoverageCounters(long covered, long missed, MetricStatus status, String reason) {
    if (covered < 0 || missed < 0) {
      throw new IllegalArgumentException("negative counters");
    }
    this.covered = covered;
    this.missed = missed;
    this.status = Objects.requireNonNull(status);
    this.reason = reason;
  }

  public static CoverageCounters measured(long covered, long missed) {
    long total = covered + missed;
    if (total == 0) {
      return new CoverageCounters(0, 0, MetricStatus.NO_ELEMENTS, "denominator is zero");
    }
    return new CoverageCounters(covered, missed, MetricStatus.MEASURED, null);
  }

  public static CoverageCounters error(String reason) {
    return new CoverageCounters(0, 0, MetricStatus.ERROR, reason);
  }

  public static CoverageCounters notRun(String reason) {
    return new CoverageCounters(0, 0, MetricStatus.NOT_RUN, reason);
  }

  public long covered() {
    return covered;
  }

  public long missed() {
    return missed;
  }

  public long total() {
    return covered + missed;
  }

  public MetricStatus status() {
    return status;
  }

  public String reason() {
    return reason;
  }

  /** Ratio in [0,1], or null when status is not MEASURED. */
  public Double ratio() {
    if (status != MetricStatus.MEASURED) {
      return null;
    }
    return covered / (double) total();
  }

  /** Percentage points with one decimal, or null. */
  public Double percent() {
    Double r = ratio();
    return r == null ? null : Math.round(r * 1000.0) / 10.0;
  }
}
