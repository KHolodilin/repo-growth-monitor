package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import java.util.List;

public record CompactBadgeModel(
    BadgeType badgeType, BadgeTheme theme, String periodWire, List<MetricLine> metrics)
    implements BadgeRenderModel {

  public CompactBadgeModel {
    metrics = metrics == null ? List.of() : List.copyOf(metrics);
  }
}
