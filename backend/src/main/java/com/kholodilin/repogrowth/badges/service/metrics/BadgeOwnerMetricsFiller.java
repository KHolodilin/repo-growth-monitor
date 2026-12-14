package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.util.BadgeKpiResolver;
import com.kholodilin.repogrowth.catalog.model.Repository;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
/** Fills profile/owner badge KPI and sparkline maps. */
public class BadgeOwnerMetricsFiller {
  private final BadgeOwnerMetricsSources sources;

  public void fill(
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
