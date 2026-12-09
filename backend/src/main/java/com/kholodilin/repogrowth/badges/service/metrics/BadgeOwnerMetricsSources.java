package com.kholodilin.repogrowth.badges.service.metrics;

import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.stats.model.StatsKpiResponse;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryResponse;
import com.kholodilin.repogrowth.traffic.model.TrafficKpiResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyHistoryResponse;
import java.util.List;

@Service
@RequiredArgsConstructor
/** Loads owner KPI/history sources for profile badge metrics. */
public class BadgeOwnerMetricsSources {
  private final StatsReadService stats;
  private final TrafficReadService traffic;
  private final BadgePublicFilter publicFilter;


  record Loaded(
      StatsKpiResponse statsKpi,
      TrafficKpiResponse trafficKpi,
      StatsHistoryResponse statsHistory,
      DailyHistoryResponse trafficHistory) {}

  public Loaded load(
      long ownerId,
      List<Repository> scoped,
      String periodWire,
      ProfileBadgeConfig config,
      boolean publicProjection) {
    List<Long> ids = scopedIds(scoped, BadgeMetric.STARS, publicProjection);
    List<Long> trafficIds = scopedIds(scoped, BadgeMetric.VIEWS, publicProjection);
    StatsKpiResponse statsKpi = ids.isEmpty() ? null : stats.ownerKpi(ownerId, ids, periodWire);
    TrafficKpiResponse trafficKpi =
        trafficIds.isEmpty() ? null : traffic.ownerKpi(ownerId, trafficIds, periodWire);
    return new Loaded(
        statsKpi,
        trafficKpi,
        statsHistory(ownerId, ids, periodWire, config.showMiniCharts()),
        trafficHistory(ownerId, trafficIds, periodWire, config.showMiniCharts()));
  }

  private List<Long> scopedIds(
      List<Repository> scoped, BadgeMetric metric, boolean publicProjection) {
    List<Repository> filtered =
        publicProjection ? publicFilter.filterForMetric(scoped, metric) : scoped;
    return publicFilter.ids(filtered);
  }

  private StatsHistoryResponse statsHistory(
      long ownerId, List<Long> ids, String periodWire, boolean miniCharts) {
    if (!miniCharts || ids.isEmpty()) {
      return null;
    }
    return stats.ownerHistoryResponse(ownerId, ids, periodWire);
  }

  private DailyHistoryResponse trafficHistory(
      long ownerId, List<Long> trafficIds, String periodWire, boolean miniCharts) {
    if (!miniCharts || trafficIds.isEmpty()) {
      return null;
    }
    return traffic.ownerDailyHistory(ownerId, trafficIds, periodWire);
  }
}
