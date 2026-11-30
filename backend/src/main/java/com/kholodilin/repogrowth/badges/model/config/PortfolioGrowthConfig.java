package com.kholodilin.repogrowth.badges.model.config;

import com.kholodilin.repogrowth.badges.model.BadgeType;

public record PortfolioGrowthConfig(Mode mode, boolean showOwner) implements BadgeConfig {

  public enum Mode {
    TOTAL_STARS,
    STARS_GAINED_PER_DAY
  }

  public PortfolioGrowthConfig {
    if (mode == null) {
      mode = Mode.TOTAL_STARS;
    }
  }

  @Override
  public BadgeType type() {
    return BadgeType.PORTFOLIO_GROWTH;
  }

  public static PortfolioGrowthConfig defaults() {
    return new PortfolioGrowthConfig(Mode.TOTAL_STARS, true);
  }
}
