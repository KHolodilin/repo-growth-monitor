package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

public final class BadgeTestSupport {
  public static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);

  private BadgeTestSupport() {}

  public static BadgeMetricsSnapshot metricsSnapshot(
      BadgeType type,
      BadgeTheme theme,
      Period period,
      String ownerLogin,
      String repositoryName,
      BadgeConfig config,
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      List<ChartPoint> portfolioPoints,
      Long portfolioTotal,
      Long portfolioGained,
      List<TopRepoItem> topRepositories,
      int topScopeCount,
      long profileViews,
      boolean publicProjection) {
    return new BadgeMetricsSnapshot(
        type,
        theme,
        period,
        ownerLogin,
        repositoryName,
        config,
        metrics,
        sparklines,
        portfolioPoints,
        portfolioTotal,
        portfolioGained,
        topRepositories,
        topScopeCount,
        profileViews,
        publicProjection);
  }

  public static TopRepositoriesModel topModel(
      BadgeTheme theme,
      String title,
      String periodWire,
      String ownerLogin,
      boolean showDescription,
      boolean showLanguage,
      boolean showMiniCharts,
      List<TopRepoItem> items) {
    long total =
        items.stream()
            .mapToLong(i -> i.selectedMetricValue() != null ? i.selectedMetricValue() : i.stars())
            .sum();
    return new TopRepositoriesModel(
        theme,
        title,
        periodWire,
        "Last 30 days",
        ownerLogin,
        true,
        true,
        true,
        false,
        "Stars",
        total > 0 ? total : null,
        Math.max(items.size(), 3),
        "30 Nov 2026",
        "http://localhost:8082/" + ownerLogin,
        showDescription,
        showLanguage,
        showMiniCharts,
        items);
  }

  public static TopRepositoriesModel topModelFlags(
      BadgeTheme theme,
      boolean showOwner,
      boolean showPortfolioTotal,
      boolean showComparisonBars,
      List<TopRepoItem> items) {
    return new TopRepositoriesModel(
        theme,
        "Top repositories",
        "30d",
        "Last 30 days",
        "acme",
        showOwner,
        showPortfolioTotal,
        showComparisonBars,
        false,
        "Stars",
        showPortfolioTotal ? 15L : null,
        5,
        "30 Nov 2026",
        "http://localhost:8082/acme",
        false,
        false,
        false,
        items);
  }
}
