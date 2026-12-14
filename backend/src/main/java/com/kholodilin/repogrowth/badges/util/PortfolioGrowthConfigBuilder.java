package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import java.util.List;
import java.util.Locale;

/** Builds {@link PortfolioGrowthConfig} from admin request fields. */
public final class PortfolioGrowthConfigBuilder {
  private PortfolioGrowthConfigBuilder() {}

  public static PortfolioGrowthConfig create(
      String portfolioMode, Boolean showOwner, List<String> metrics) {
    PortfolioGrowthConfig.Mode mode =
        portfolioMode == null
            ? PortfolioGrowthConfig.Mode.TOTAL_STARS
            : PortfolioGrowthConfig.Mode.valueOf(portfolioMode.toUpperCase(Locale.ROOT));
    return new PortfolioGrowthConfig(
        mode,
        showOwner == null || showOwner,
        BadgeConfigParsing.firstMetricOr(metrics, BadgeMetric.STARS));
  }
}
