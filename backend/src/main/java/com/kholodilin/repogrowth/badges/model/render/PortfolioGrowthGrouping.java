package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.common.model.period.Period;

/** Computed chart detail for Portfolio growth (not a user toggle). */
public enum PortfolioGrowthGrouping {
  DAILY("Daily"),
  WEEKLY("Weekly"),
  MONTHLY("Monthly");

  private final String label;

  PortfolioGrowthGrouping(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }

  /** Total series detail by period. */
  public static PortfolioGrowthGrouping forTotal(Period period) {
    return switch (period) {
      case D7, D30, D90 -> DAILY;
      case Y1 -> WEEKLY;
      case ALL -> MONTHLY;
      default -> DAILY;
    };
  }

  /** Gains series detail by period. */
  public static PortfolioGrowthGrouping forGains(Period period) {
    return switch (period) {
      case D7, D30 -> DAILY;
      case D90 -> WEEKLY;
      case Y1, ALL -> MONTHLY;
      default -> DAILY;
    };
  }
}
