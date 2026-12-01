package com.kholodilin.repogrowth.badges.model.config;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;

public record PortfolioGrowthConfig(Mode mode, boolean showOwner, BadgeMetric metric)
    implements BadgeConfig {

  public enum Mode {
    TOTAL_STARS,
    STARS_GAINED_PER_DAY
  }

  public PortfolioGrowthConfig {
    if (mode == null) {
      mode = Mode.TOTAL_STARS;
    }
    if (metric == null) {
      metric = BadgeMetric.STARS;
    }
  }

  /** Backward-compatible constructor for stars-only callers. */
  public PortfolioGrowthConfig(Mode mode, boolean showOwner) {
    this(mode, showOwner, BadgeMetric.STARS);
  }

  @Override
  public BadgeType type() {
    return BadgeType.PORTFOLIO_GROWTH;
  }

  public static PortfolioGrowthConfig defaults() {
    return new PortfolioGrowthConfig(Mode.TOTAL_STARS, true, BadgeMetric.STARS);
  }
}
