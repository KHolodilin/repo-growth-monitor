package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.common.model.kpi.DataStatus;
import com.kholodilin.repogrowth.common.model.kpi.KpiValue;
import com.kholodilin.repogrowth.stats.model.StatsKpiResponse;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryPoint;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryResponse;
import com.kholodilin.repogrowth.traffic.model.TrafficKpiResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyHistoryResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyPoint;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Resolves KPI values and sparklines for badge metrics without large switches. */
public final class BadgeKpiResolver {
  private static final Map<BadgeMetric, BiFunction<StatsKpiResponse, TrafficKpiResponse, KpiValue>>
      KPI = new EnumMap<>(BadgeMetric.class);

  private static final Map<BadgeMetric, Function<StatsHistoryPoint, Integer>> STATS_SPARK =
      new EnumMap<>(BadgeMetric.class);

  private static final Map<BadgeMetric, Function<DailyPoint, Long>> TRAFFIC_SPARK =
      new EnumMap<>(BadgeMetric.class);

  static {
    KPI.put(BadgeMetric.STARS, (stats, traffic) -> stats == null ? null : stats.metrics().stars());
    KPI.put(BadgeMetric.FORKS, (stats, traffic) -> stats == null ? null : stats.metrics().forks());
    KPI.put(
        BadgeMetric.WATCHERS,
        (stats, traffic) -> stats == null ? null : stats.metrics().watchers());
    KPI.put(
        BadgeMetric.UNIQUE_CONTRIBUTORS,
        (stats, traffic) -> stats == null ? null : stats.metrics().contributors());
    KPI.put(
        BadgeMetric.VIEWS, (stats, traffic) -> traffic == null ? null : traffic.metrics().views());
    KPI.put(
        BadgeMetric.VISITORS,
        (stats, traffic) -> traffic == null ? null : traffic.metrics().visitors());
    KPI.put(
        BadgeMetric.UNIQUE_CLONERS,
        (stats, traffic) -> traffic == null ? null : traffic.metrics().uniqueCloners());

    STATS_SPARK.put(BadgeMetric.STARS, StatsHistoryPoint::stars);
    STATS_SPARK.put(BadgeMetric.FORKS, StatsHistoryPoint::forks);
    STATS_SPARK.put(BadgeMetric.WATCHERS, StatsHistoryPoint::watchers);
    STATS_SPARK.put(BadgeMetric.UNIQUE_CONTRIBUTORS, StatsHistoryPoint::contributors);

    TRAFFIC_SPARK.put(BadgeMetric.VIEWS, DailyPoint::views);
    TRAFFIC_SPARK.put(BadgeMetric.VISITORS, DailyPoint::visitors);
    TRAFFIC_SPARK.put(BadgeMetric.UNIQUE_CLONERS, DailyPoint::uniqueCloners);
  }

  private BadgeKpiResolver() {}

  public static void putMetric(
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      BadgeMetric metric,
      StatsKpiResponse statsKpi,
      TrafficKpiResponse trafficKpi,
      int repositoryCount) {
    if (metric == BadgeMetric.REPOSITORIES) {
      metrics.put(metric, BadgeMetricsSnapshot.MetricValue.of((long) repositoryCount, null));
      return;
    }
    if (metric == BadgeMetric.PROFILE_VIEWS) {
      return;
    }
    metrics.put(metric, fromKpi(resolveKpi(metric, statsKpi, trafficKpi)));
  }

  public static KpiValue resolveKpi(
      BadgeMetric metric, StatsKpiResponse statsKpi, TrafficKpiResponse trafficKpi) {
    BiFunction<StatsKpiResponse, TrafficKpiResponse, KpiValue> resolver = KPI.get(metric);
    return resolver == null ? null : resolver.apply(statsKpi, trafficKpi);
  }

  public static BadgeMetricsSnapshot.MetricValue fromKpi(KpiValue kpi) {
    if (kpi == null || kpi.dataStatus() == DataStatus.MISSING || kpi.value() == null) {
      return BadgeMetricsSnapshot.MetricValue.absent();
    }
    Long change =
        kpi.change() == null || kpi.change().absolute() == null
            ? null
            : kpi.change().absolute().longValue();
    Double changePercent =
        kpi.change() == null || kpi.change().percent() == null
            ? null
            : kpi.change().percent().doubleValue();
    return BadgeMetricsSnapshot.MetricValue.of(kpi.value().longValue(), change, changePercent);
  }

  public static void putSparkline(
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      BadgeMetric metric,
      StatsHistoryResponse statsHistory,
      DailyHistoryResponse trafficHistory) {
    if (metric.isStats() && statsHistory != null) {
      sparklines.put(metric, statsSparkline(metric, statsHistory.points()));
    } else if (metric.isTraffic() && trafficHistory != null) {
      sparklines.put(metric, trafficSparkline(metric, trafficHistory.points()));
    }
  }

  public static List<ChartPoint> statsSparkline(
      BadgeMetric metric, List<StatsHistoryPoint> points) {
    Function<StatsHistoryPoint, Integer> reader = STATS_SPARK.get(metric);
    List<ChartPoint> out = new ArrayList<>();
    if (reader == null) {
      return out;
    }
    for (StatsHistoryPoint point : points) {
      Integer value = reader.apply(point);
      if (value != null) {
        out.add(new ChartPoint(point.date(), value.longValue()));
      }
    }
    return out;
  }

  public static List<ChartPoint> trafficSparkline(BadgeMetric metric, List<DailyPoint> points) {
    Function<DailyPoint, Long> reader = TRAFFIC_SPARK.get(metric);
    List<ChartPoint> out = new ArrayList<>();
    if (reader == null) {
      return out;
    }
    for (DailyPoint point : points) {
      Long value = reader.apply(point);
      if (value != null) {
        out.add(new ChartPoint(point.date(), value));
      }
    }
    return out;
  }
}
