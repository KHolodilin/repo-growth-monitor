package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import java.util.List;

public record PortfolioGrowthModel(
    BadgeTheme theme,
    String title,
    String periodWire,
    String periodLabel,
    String ownerLogin,
    boolean showOwner,
    String brandHref,
    Long total,
    Long gained,
    PortfolioGrowthConfig.Mode mode,
    List<ChartPoint> points,
    List<String> xLabels)
    implements BadgeRenderModel {

  public PortfolioGrowthModel {
    points = points == null ? List.of() : List.copyOf(points);
    xLabels = xLabels == null ? List.of() : List.copyOf(xLabels);
    if (ownerLogin == null) {
      ownerLogin = "";
    }
    if (periodLabel == null) {
      periodLabel = "";
    }
    if (brandHref == null) {
      brandHref = "";
    }
  }
}
