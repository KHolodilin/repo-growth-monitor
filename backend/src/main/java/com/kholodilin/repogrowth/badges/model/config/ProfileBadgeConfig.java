package com.kholodilin.repogrowth.badges.model.config;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import java.util.List;

public record ProfileBadgeConfig(
    BadgeFormat format,
    List<BadgeMetric> metrics,
    boolean showChange,
    boolean showMiniCharts,
    boolean includeProfileViews,
    boolean showOwner)
    implements BadgeConfig {

  public ProfileBadgeConfig {
    if (format == null) {
      format = BadgeFormat.DEFAULT;
    }
    metrics = metrics == null ? List.of() : List.copyOf(metrics);
  }

  @Override
  public BadgeType type() {
    return BadgeType.PROFILE;
  }

  public static ProfileBadgeConfig defaults() {
    return new ProfileBadgeConfig(
        BadgeFormat.STATISTICS_CARD,
        List.of(
            BadgeMetric.STARS,
            BadgeMetric.FORKS,
            BadgeMetric.WATCHERS,
            BadgeMetric.UNIQUE_CONTRIBUTORS),
        true,
        true,
        false,
        true);
  }
}
