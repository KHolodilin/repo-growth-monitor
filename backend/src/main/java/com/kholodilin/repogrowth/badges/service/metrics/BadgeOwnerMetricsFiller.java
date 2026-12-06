package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.util.List;
import java.util.Map;

/** Fills profile/owner badge KPI and sparkline maps. */
final class BadgeOwnerMetricsFiller {
  private final BadgeOwnerMetricsSources sources;

  BadgeOwnerMetricsFiller(
      StatsReadService stats, TrafficReadService traffic, BadgePublicFilter publicFilter) {
    this.sources = new BadgeOwnerMetricsSources(stats, traffic, publicFilter);
  }

  void fill(
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      List<BadgeMetric> requested,
      long ownerId,
      List<Repository> scoped,
      String periodWire,
      ProfileBadgeConfig config,
      boolean publicProjection) {
    BadgeOwnerMetricsSources.Loaded loaded =
        sources.load(ownerId, scoped, periodWire, config, publicProjection);
    for (BadgeMetric metric : requested) {
      BadgeKpiResolver.putMetric(
          metrics, metric, loaded.statsKpi(), loaded.trafficKpi(), scoped.size());
      if (config.showMiniCharts()) {
        BadgeKpiResolver.putSparkline(
            sparklines, metric, loaded.statsHistory(), loaded.trafficHistory());
      }
    }
    putRepositoriesMetric(metrics, requested, scoped.size());
  }

  private static void putRepositoriesMetric(
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      List<BadgeMetric> requested,
      int repositoryCount) {
    if (!requested.contains(BadgeMetric.REPOSITORIES)) {
      return;
    }
    metrics.put(
        BadgeMetric.REPOSITORIES,
        BadgeMetricsSnapshot.MetricValue.of((long) repositoryCount, null));
  }
}
