package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.List;
import java.util.Map;

/** Consistent metrics snapshot for admin or public projection. */
public record BadgeMetricsSnapshot(
    BadgeType badgeType,
    BadgeTheme theme,
    Period period,
    String ownerLogin,
    String repositoryName,
    BadgeConfig config,
    Map<BadgeMetric, MetricValue> metrics,
    Map<BadgeMetric, List<ChartPoint>> sparklines,
    List<ChartPoint> portfolioPoints,
    Long portfolioTotal,
    Long portfolioGained,
    List<TopRepoItem> topRepositories,
    int topScopeCount,
    long profileViews,
    boolean publicProjection) {

  public BadgeMetricsSnapshot {
    metrics = metrics == null ? Map.of() : Map.copyOf(metrics);
    sparklines = sparklines == null ? Map.of() : Map.copyOf(sparklines);
    portfolioPoints = portfolioPoints == null ? List.of() : List.copyOf(portfolioPoints);
    topRepositories = topRepositories == null ? List.of() : List.copyOf(topRepositories);
  }

  public record MetricValue(Long value, Long change, Double changePercent, boolean missing) {
    public static MetricValue of(Long value, Long change) {
      return of(value, change, null);
    }

    public static MetricValue of(Long value, Long change, Double changePercent) {
      return new MetricValue(value, change, changePercent, value == null);
    }

    public static MetricValue absent() {
      return new MetricValue(null, null, null, true);
    }
  }
}
