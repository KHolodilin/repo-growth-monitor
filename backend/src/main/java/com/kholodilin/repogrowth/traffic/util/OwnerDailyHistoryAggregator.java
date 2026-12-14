package com.kholodilin.repogrowth.traffic.util;

import com.kholodilin.repogrowth.common.model.kpi.KpiScope;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.common.model.period.DateRange;
import com.kholodilin.repogrowth.common.util.PeriodParser;
import com.kholodilin.repogrowth.traffic.model.TrafficDaily;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyHistoryResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyPoint;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Aggregates per-day traffic across readable owner repositories from preloaded rows. */
public final class OwnerDailyHistoryAggregator {

  private OwnerDailyHistoryAggregator() {}

  public static DailyHistoryResponse build(
      long ownerId,
      List<Long> readableRepositoryIds,
      DashboardPeriod period,
      LocalDate end,
      List<TrafficDaily> historyRows) {
    Map<LocalDate, long[]> byDate = new TreeMap<>();
    Map<LocalDate, Set<Long>> observedRepos = new HashMap<>();
    for (TrafficDaily day : historyRows) {
      if (day.trafficDate().isAfter(end)) {
        continue;
      }
      long[] bucket = byDate.computeIfAbsent(day.trafficDate(), ignored -> new long[] {0, 0, 0, 0});
      bucket[0] += day.views();
      bucket[1] += day.uniqueVisitors();
      bucket[2] += day.clones();
      bucket[3] += day.uniqueCloners();
      observedRepos
          .computeIfAbsent(day.trafficDate(), ignored -> new HashSet<>())
          .add(day.repositoryId());
    }
    List<DailyPoint> points = toPoints(byDate, observedRepos, readableRepositoryIds.size());
    return new DailyHistoryResponse(
        KpiScope.OWNER,
        Long.toString(ownerId),
        PeriodParser.parse(period.value()),
        new DateRange(period.from(), period.to()),
        points,
        null,
        null);
  }

  private static List<DailyPoint> toPoints(
      Map<LocalDate, long[]> byDate, Map<LocalDate, Set<Long>> observedRepos, int expectedRepos) {
    List<DailyPoint> points = new ArrayList<>();
    for (var entry : byDate.entrySet()) {
      long[] v = entry.getValue();
      boolean complete =
          observedRepos.getOrDefault(entry.getKey(), Set.of()).size() == expectedRepos;
      points.add(
          new DailyPoint(
              entry.getKey(),
              complete ? v[0] : null,
              complete ? v[1] : null,
              complete ? v[2] : null,
              complete ? v[3] : null));
    }
    return points;
  }
}
