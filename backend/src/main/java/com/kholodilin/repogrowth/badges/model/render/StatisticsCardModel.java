package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import java.util.List;

public record StatisticsCardModel(
    BadgeType badgeType,
    BadgeTheme theme,
    String title,
    String subtitle,
    String periodWire,
    boolean showChange,
    boolean showMiniCharts,
    boolean showOwner,
    String ownerLogin,
    String brandHref,
    List<MetricLine> metrics)
    implements BadgeRenderModel {

  public StatisticsCardModel {
    metrics = metrics == null ? List.of() : List.copyOf(metrics);
    if (ownerLogin == null) {
      ownerLogin = "";
    }
    if (brandHref == null) {
      brandHref = "";
    }
  }
}
