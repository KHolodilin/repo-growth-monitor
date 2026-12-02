package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import java.util.List;

public record PortfolioGrowthModel(
    BadgeTheme theme,
    String title,
    String periodWire,
    String periodLabel,
    String rangeLabel,
    String ownerLogin,
    boolean showOwner,
    String brandHref,
    String dataDate,
    Long total,
    Long gained,
    BadgeMetric metric,
    PortfolioGrowthConfig.Mode mode,
    PortfolioGrowthGrouping grouping,
    String plotCaption,
    List<ChartPoint> points,
    List<String> xLabels,
    List<String> yLabels)
    implements BadgeRenderModel {

  public PortfolioGrowthModel {
    points = points == null ? List.of() : List.copyOf(points);
    xLabels = xLabels == null ? List.of() : List.copyOf(xLabels);
    yLabels = yLabels == null ? List.of() : List.copyOf(yLabels);
    if (ownerLogin == null) {
      ownerLogin = "";
    }
    if (periodLabel == null) {
      periodLabel = "";
    }
    if (rangeLabel == null) {
      rangeLabel = "";
    }
    if (brandHref == null) {
      brandHref = "";
    }
    if (dataDate == null) {
      dataDate = "";
    }
    if (plotCaption == null) {
      plotCaption = "";
    }
    if (grouping == null) {
      grouping = PortfolioGrowthGrouping.DAILY;
    }
    if (metric == null) {
      metric = BadgeMetric.STARS;
    }
  }
}
