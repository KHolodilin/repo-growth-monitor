package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import java.util.List;

/** Test helpers for the expanded PortfolioGrowthModel. */
final class PortfolioGrowthModels {
  private PortfolioGrowthModels() {}

  static PortfolioGrowthModel model(
      BadgeTheme theme,
      String title,
      String periodWire,
      String periodLabel,
      String owner,
      boolean showOwner,
      String brandHref,
      Long total,
      Long gained,
      PortfolioGrowthConfig.Mode mode,
      List<ChartPoint> points,
      List<String> xLabels) {
    boolean gains = mode == PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY;
    return new PortfolioGrowthModel(
        theme,
        title,
        periodWire,
        periodLabel,
        "",
        owner,
        showOwner,
        brandHref,
        "Dec 1, 2026",
        total,
        gained,
        BadgeMetric.STARS,
        mode,
        gains ? PortfolioGrowthGrouping.DAILY : PortfolioGrowthGrouping.DAILY,
        gains ? "Daily change." : "",
        points,
        xLabels,
        List.of());
  }
}
