package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Groups daily portfolio totals into the period/mode detail required by the Portfolio growth TZ.
 * Missing days stay omitted (never zero-filled). First observed total is never treated as a gain.
 */
public final class PortfolioGrowthAggregator {
  private PortfolioGrowthAggregator() {}

  public record Series(List<ChartPoint> points, Long total, Long gained) {}

  public static Series aggregate(
      TreeMap<LocalDate, Long> dailyTotals,
      Map<LocalDate, Set<Long>> observed,
      int scopedCount,
      Period period,
      PortfolioGrowthConfig.Mode mode) {
    TreeMap<LocalDate, Long> complete = new TreeMap<>();
    for (var entry : dailyTotals.entrySet()) {
      if (observed != null
          && observed.getOrDefault(entry.getKey(), Set.of()).size() != scopedCount) {
        continue;
      }
      complete.put(entry.getKey(), entry.getValue());
    }
    if (complete.isEmpty()) {
      return new Series(List.of(), null, null);
    }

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
    Long lastTotal = previous;
    Long gainedValue = anyDelta ? signedNet : null;

    boolean gainsMode = mode == PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY;
    PortfolioGrowthGrouping grouping =
        gainsMode
            ? PortfolioGrowthGrouping.forGains(period)
            : PortfolioGrowthGrouping.forTotal(period);

    List<ChartPoint> points =
        gainsMode ? groupGains(dailyDeltas, grouping) : groupTotals(complete, grouping);

    return new Series(points, lastTotal, gainedValue);
  }

  /**
   * Traffic rows are already daily increments (not cumulative levels). TOTAL accumulates then
   * groups; GAINS groups the increments. Period gained equals the sum of all increments.
   */
  public static Series aggregateTrafficIncrements(
      TreeMap<LocalDate, Long> dailyIncrements, Period period, PortfolioGrowthConfig.Mode mode) {
    if (dailyIncrements == null || dailyIncrements.isEmpty()) {
      return new Series(List.of(), null, null);
    }
    long periodTotal = 0L;
    for (Long value : dailyIncrements.values()) {
      periodTotal += value;
    }
    boolean gainsMode = mode == PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY;
    if (gainsMode) {
      PortfolioGrowthGrouping grouping = PortfolioGrowthGrouping.forGains(period);
      return new Series(groupGains(dailyIncrements, grouping), periodTotal, periodTotal);
    }
    TreeMap<LocalDate, Long> cumulative = new TreeMap<>();
    long running = 0L;
    for (var entry : dailyIncrements.entrySet()) {
      running += entry.getValue();
      cumulative.put(entry.getKey(), running);
    }
    PortfolioGrowthGrouping grouping = PortfolioGrowthGrouping.forTotal(period);
    return new Series(groupTotals(cumulative, grouping), running, periodTotal);
  }

  private static List<ChartPoint> groupTotals(
      TreeMap<LocalDate, Long> dailyTotals, PortfolioGrowthGrouping grouping) {
    TreeMap<LocalDate, Long> buckets = new TreeMap<>();
    for (var entry : dailyTotals.entrySet()) {
      LocalDate key = bucketStart(entry.getKey(), grouping);
      buckets.put(key, entry.getValue()); // last-of-bucket wins via chronological overwrite
    }
    List<ChartPoint> out = new ArrayList<>();
    for (var entry : buckets.entrySet()) {
      out.add(new ChartPoint(entry.getKey(), entry.getValue()));
    }
    return out;
  }

  private static List<ChartPoint> groupGains(
      TreeMap<LocalDate, Long> dailyDeltas, PortfolioGrowthGrouping grouping) {
    TreeMap<LocalDate, Long> buckets = new TreeMap<>();
    for (var entry : dailyDeltas.entrySet()) {
      LocalDate key = bucketStart(entry.getKey(), grouping);
      buckets.merge(key, entry.getValue(), Long::sum);
    }
    List<ChartPoint> out = new ArrayList<>();
    for (var entry : buckets.entrySet()) {
      out.add(new ChartPoint(entry.getKey(), entry.getValue()));
    }
    return out;
  }

  private static LocalDate bucketStart(LocalDate date, PortfolioGrowthGrouping grouping) {
    return switch (grouping) {
      case DAILY -> date;
      case WEEKLY -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
      case MONTHLY -> date.withDayOfMonth(1);
    };
  }
}
