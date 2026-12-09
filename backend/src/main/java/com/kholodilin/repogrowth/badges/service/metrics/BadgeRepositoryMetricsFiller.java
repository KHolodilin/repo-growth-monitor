package com.kholodilin.repogrowth.badges.service.metrics;

import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.stats.model.StatsKpiResponse;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryResponse;
import com.kholodilin.repogrowth.traffic.model.TrafficKpiResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyHistoryResponse;
import java.util.List;
import java.util.Map;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.util.BadgeKpiResolver;

@Service
@RequiredArgsConstructor
/** Fills repository badge KPI and sparkline maps. */
public class BadgeRepositoryMetricsFiller {
  private final StatsReadService stats;
  private final TrafficReadService traffic;
  private final BadgePublicFilter publicFilter;


  public void fill(
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      List<BadgeMetric> requested,
      long repositoryId,
      String periodWire,
      boolean miniCharts,
      boolean publicProjection) {
    boolean statsAllowed = !publicProjection || publicFilter.allowsStats(repositoryId);
    StatsKpiResponse statsKpi = statsAllowed ? stats.repositoryKpi(repositoryId, periodWire) : null;
    boolean trafficAllowed = !publicProjection || publicFilter.allowsTraffic(repositoryId);
    TrafficKpiResponse trafficKpi =
        trafficAllowed ? traffic.repositoryKpi(repositoryId, periodWire) : null;
    StatsHistoryResponse statsHistory =
        miniCharts && statsAllowed
            ? stats.repositoryHistoryResponse(repositoryId, periodWire)
            : null;
    DailyHistoryResponse trafficHistory =
        miniCharts && trafficAllowed ? traffic.dailyHistory(repositoryId, periodWire) : null;
    for (BadgeMetric metric : requested) {
      putOne(
          metrics,
          sparklines,
          metric,
          statsKpi,
          trafficKpi,
          statsHistory,
          trafficHistory,
          miniCharts,
          statsAllowed,
          trafficAllowed);
    }
  }

  private static void putOne(
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      BadgeMetric metric,
      StatsKpiResponse statsKpi,
      TrafficKpiResponse trafficKpi,
      StatsHistoryResponse statsHistory,
      DailyHistoryResponse trafficHistory,
      boolean miniCharts,
      boolean statsAllowed,
      boolean trafficAllowed) {
    if (metric.isStats() && !statsAllowed) {
      metrics.put(metric, BadgeMetricsSnapshot.MetricValue.absent());
      return;
    }
    if (metric.isTraffic() && !trafficAllowed) {
      metrics.put(metric, BadgeMetricsSnapshot.MetricValue.absent());
      return;
    }
    BadgeKpiResolver.putMetric(metrics, metric, statsKpi, trafficKpi, 1);
    if (miniCharts) {
      BadgeKpiResolver.putSparkline(sparklines, metric, statsHistory, trafficHistory);
    }
  }
}
