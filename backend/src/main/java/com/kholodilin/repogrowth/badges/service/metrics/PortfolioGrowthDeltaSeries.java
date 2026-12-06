package com.kholodilin.repogrowth.badges.service.metrics;

import java.time.LocalDate;
import java.util.TreeMap;

/** Derives day-over-day deltas and net gain from complete cumulative totals. */
final class PortfolioGrowthDeltaSeries {
  private PortfolioGrowthDeltaSeries() {}

  record Result(TreeMap<LocalDate, Long> dailyDeltas, Long lastTotal, Long gained) {}

  static Result fromTotals(TreeMap<LocalDate, Long> complete) {
    Long previous = null;
    long signedNet = 0L;
    boolean anyDelta = false;
    TreeMap<LocalDate, Long> dailyDeltas = new TreeMap<>();
    for (var entry : complete.entrySet()) {
      long total = entry.getValue();
      if (previous != null) {
        long delta = total - previous;
        dailyDeltas.put(entry.getKey(), delta);
        signedNet += delta;
        anyDelta = true;
      }
      previous = total;
    }
    return new Result(dailyDeltas, previous, anyDelta ? signedNet : null);
  }
}
