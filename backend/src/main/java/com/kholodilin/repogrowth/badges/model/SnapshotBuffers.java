package com.kholodilin.repogrowth.badges.model;

import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesData;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Mutable accumulators for one badge metrics snapshot assembly. */
public final class SnapshotBuffers {
  public final Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics =
      new EnumMap<>(BadgeMetric.class);
  public final Map<BadgeMetric, List<ChartPoint>> sparklines = new EnumMap<>(BadgeMetric.class);
  public List<ChartPoint> portfolioPoints = List.of();
  public Long portfolioTotal;
  public Long portfolioGained;
  public List<TopRepoItem> top = List.of();
  public int topScopeCount;
  public MostUsedLanguagesData languages = MostUsedLanguagesData.empty();

  public BadgeMetricsSnapshot toSnapshot(
      BadgeType type,
      BadgeTheme theme,
      Period period,
      String ownerLogin,
      String repoName,
      BadgeConfig config,
      long profileViews,
      boolean publicProjection) {
    return new BadgeMetricsSnapshot(
        type,
        theme,
        period,
        ownerLogin,
        repoName,
        config,
        metrics,
        sparklines,
        portfolioPoints,
        portfolioTotal,
        portfolioGained,
        top,
        topScopeCount,
        profileViews,
        publicProjection,
        languages);
  }
}
