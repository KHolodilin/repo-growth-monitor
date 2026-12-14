package com.kholodilin.repogrowth.traffic.model;

/** Observed vs expected traffic days for a KPI window. */
public record TrafficCoverage(long observedDays, long expectedDays) {
  public boolean complete() {
    return expectedDays > 0 && observedDays == expectedDays;
  }
}
