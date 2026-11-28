package com.kholodilin.repogrowth.common.model.period;

import java.time.LocalDate;

public record DashboardPeriod(
    String value, LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo) {

  public static final String DEFAULT = Period.DEFAULT.wire();

  public static DashboardPeriod of(Period period, LocalDate today, LocalDate earliestTrafficDate) {
    DateRange range = PeriodRanges.resolve(period, today, earliestTrafficDate);
    if (period.allTime()) {
      return new DashboardPeriod(period.wire(), range.from(), range.to(), null, null);
    }
    var comparison = PeriodRanges.comparison(range).orElseThrow();
    return new DashboardPeriod(
        period.wire(), range.from(), range.to(), comparison.from(), comparison.to());
  }

  public static DashboardPeriod of(String raw, LocalDate today, LocalDate earliestTrafficDate) {
    Period period =
        Period.tryParse(raw)
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        "Unsupported period: " + (raw == null ? "" : raw.trim())));
    return of(period, today, earliestTrafficDate);
  }

  public boolean allTime() {
    return Period.ALL.wire().equals(value);
  }

  /**
   * Null/blank become the product default ({@value #DEFAULT}). Any other unsupported value is a
   * validation error — never a silent fallback to another period.
   */
  public static String normalize(String raw) {
    return Period.tryParse(raw)
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "Unsupported period: " + (raw == null ? "" : raw.trim())))
        .wire();
  }
}
