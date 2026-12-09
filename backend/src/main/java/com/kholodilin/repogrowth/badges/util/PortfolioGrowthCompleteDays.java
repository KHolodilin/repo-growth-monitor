package com.kholodilin.repogrowth.badges.util;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Keeps only portfolio days where every scoped repository contributed an observation. */
public final class PortfolioGrowthCompleteDays {
  private PortfolioGrowthCompleteDays() {}

  public static TreeMap<LocalDate, Long> filter(
      TreeMap<LocalDate, Long> dailyTotals, Map<LocalDate, Set<Long>> observed, int scopedCount) {
    TreeMap<LocalDate, Long> complete = new TreeMap<>();
    for (var entry : dailyTotals.entrySet()) {
      if (observed != null
          && observed.getOrDefault(entry.getKey(), Set.of()).size() != scopedCount) {
        continue;
      }
      complete.put(entry.getKey(), entry.getValue());
    }
    return complete;
  }
}
