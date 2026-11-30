package com.kholodilin.repogrowth.badges.model.config;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import java.util.List;

public record RepositoryBadgeConfig(
    BadgeFormat format,
    List<BadgeMetric> metrics,
    boolean showChange,
    boolean showMiniCharts,
    boolean showOwner)
    implements BadgeConfig {

  public RepositoryBadgeConfig {
    if (format == null) {
      format = BadgeFormat.DEFAULT;
    }
    metrics = metrics == null ? List.of() : List.copyOf(metrics);
  }

  @Override
  public BadgeType type() {
    return BadgeType.REPOSITORY;
  }

  public static RepositoryBadgeConfig defaults() {
    return new RepositoryBadgeConfig(
        BadgeFormat.STATISTICS_CARD,
        List.of(
            BadgeMetric.STARS,
            BadgeMetric.FORKS,
            BadgeMetric.VIEWS,
            BadgeMetric.VISITORS,
            BadgeMetric.UNIQUE_CLONERS),
        true,
        true,
        true);
  }
}
