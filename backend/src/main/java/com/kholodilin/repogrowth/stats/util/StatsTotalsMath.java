package com.kholodilin.repogrowth.stats.util;

import com.kholodilin.repogrowth.common.model.GrowthMath;
import com.kholodilin.repogrowth.stats.model.RepositoryDailyStats;
import com.kholodilin.repogrowth.stats.service.AdminStatsHistoryService;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryPoint;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsMetricTotal;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsTotals;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Tip-level stats totals and growth for repository/owner history. */
public final class StatsTotalsMath {

  private StatsTotalsMath() {}

  public static StatsTotals statsTotals(
      RepositoryDailyStats latest, List<StatsHistoryPoint> points, boolean allTime) {
    Ends ends = ends(points, allTime);
    return new StatsTotals(
        metric(latest, RepositoryDailyStats::stars, ends, StatsHistoryPoint::stars),
        metric(latest, RepositoryDailyStats::forks, ends, StatsHistoryPoint::forks),
        metric(latest, RepositoryDailyStats::watchers, ends, StatsHistoryPoint::watchers),
        metric(latest, RepositoryDailyStats::contributors, ends, StatsHistoryPoint::contributors));
  }

  public static StatsTotals ownerTotals(
      Integer publishedStars,
      Integer publishedForks,
      Integer publishedWatchers,
      Integer publishedContributors,
      int rawStars,
      int rawForks,
      int rawWatchers,
      int rawContributors,
      List<StatsHistoryPoint> points,
      boolean allTime) {
    Ends ends = ends(points, allTime);
    return new StatsTotals(
        ownerMetric(publishedStars, ends, StatsHistoryPoint::stars, rawStars),
        ownerMetric(publishedForks, ends, StatsHistoryPoint::forks, rawForks),
        ownerMetric(publishedWatchers, ends, StatsHistoryPoint::watchers, rawWatchers),
        ownerMetric(publishedContributors, ends, StatsHistoryPoint::contributors, rawContributors));
  }

  public static AdminStatsHistoryService.StatsTotals adminStatsTotals(
      RepositoryDailyStats latest,
      List<AdminStatsHistoryService.StatsHistoryPoint> points,
      boolean allTime) {
    AdminEnds ends = adminEnds(points, allTime);
    return new AdminStatsHistoryService.StatsTotals(
        adminMetric(
            tip(latest, RepositoryDailyStats::stars),
            ends.starsBaseline(),
            ends.starsCurrent(),
            ends.comparable()),
        adminMetric(
            tip(latest, RepositoryDailyStats::forks),
            ends.forksBaseline(),
            ends.forksCurrent(),
            ends.comparable()),
        adminMetric(
            tip(latest, RepositoryDailyStats::watchers),
            ends.watchersBaseline(),
            ends.watchersCurrent(),
            ends.comparable()),
        adminMetric(
            tip(latest, RepositoryDailyStats::contributors),
            ends.contributorsBaseline(),
            ends.contributorsCurrent(),
            ends.comparable()));
  }

  private record Ends(boolean comparable, StatsHistoryPoint first, StatsHistoryPoint last) {}

  private record AdminEnds(
      boolean comparable,
      int starsBaseline,
      int starsCurrent,
      int forksBaseline,
      int forksCurrent,
      int watchersBaseline,
      int watchersCurrent,
      int contributorsBaseline,
      int contributorsCurrent) {}

  private static Ends ends(List<StatsHistoryPoint> points, boolean allTime) {
    boolean comparable = !allTime && points.size() >= 2;
    return new Ends(
        comparable, comparable ? points.getFirst() : null, comparable ? points.getLast() : null);
  }

  private static AdminEnds adminEnds(
      List<AdminStatsHistoryService.StatsHistoryPoint> points, boolean allTime) {
    boolean comparable = !allTime && points.size() >= 2;
    AdminStatsHistoryService.StatsHistoryPoint first = comparable ? points.getFirst() : null;
    AdminStatsHistoryService.StatsHistoryPoint last = comparable ? points.getLast() : null;
    return new AdminEnds(
        comparable,
        adminValue(first, AdminStatsHistoryService.StatsHistoryPoint::stars),
        adminValue(last, AdminStatsHistoryService.StatsHistoryPoint::stars),
        adminValue(first, AdminStatsHistoryService.StatsHistoryPoint::forks),
        adminValue(last, AdminStatsHistoryService.StatsHistoryPoint::forks),
        adminValue(first, AdminStatsHistoryService.StatsHistoryPoint::watchers),
        adminValue(last, AdminStatsHistoryService.StatsHistoryPoint::watchers),
        adminValue(first, AdminStatsHistoryService.StatsHistoryPoint::contributors),
        adminValue(last, AdminStatsHistoryService.StatsHistoryPoint::contributors));
  }

  private static int adminValue(
      AdminStatsHistoryService.StatsHistoryPoint point,
      ToIntFunction<AdminStatsHistoryService.StatsHistoryPoint> metric) {
    return point == null ? 0 : metric.applyAsInt(point);
  }

  private static Integer tip(
      RepositoryDailyStats latest, ToIntFunction<RepositoryDailyStats> metric) {
    return latest == null ? null : metric.applyAsInt(latest);
  }

  private static StatsMetricTotal metric(
      RepositoryDailyStats latest,
      ToIntFunction<RepositoryDailyStats> tipMetric,
      Ends ends,
      Function<StatsHistoryPoint, Integer> series) {
    Integer value = tip(latest, tipMetric);
    return level(
        value, baseline(ends.first(), series), tipValue(ends.last(), series), ends.comparable());
  }

  private static StatsMetricTotal ownerMetric(
      Integer published, Ends ends, Function<StatsHistoryPoint, Integer> series, int raw) {
    return level(
        published,
        baseline(ends.first(), series),
        lastOrRaw(ends.last(), series, raw),
        ends.comparable() && published != null);
  }

  private static int baseline(
      StatsHistoryPoint first, Function<StatsHistoryPoint, Integer> series) {
    Integer value = first == null ? null : series.apply(first);
    return value == null ? 0 : value;
  }

  private static int tipValue(StatsHistoryPoint last, Function<StatsHistoryPoint, Integer> series) {
    Integer value = last == null ? null : series.apply(last);
    return value == null ? 0 : value;
  }

  private static int lastOrRaw(
      StatsHistoryPoint last, Function<StatsHistoryPoint, Integer> series, int raw) {
    Integer value = last == null ? null : series.apply(last);
    return value == null ? raw : value;
  }

  private static StatsMetricTotal level(
      Integer latest, int baseline, int current, boolean comparable) {
    if (!comparable) {
      return new StatsMetricTotal(latest, null, null);
    }
    return new StatsMetricTotal(latest, current - baseline, GrowthMath.percent(current, baseline));
  }

  private static AdminStatsHistoryService.StatsMetricTotal adminMetric(
      Integer latest, int baseline, int current, boolean comparable) {
    if (!comparable) {
      return new AdminStatsHistoryService.StatsMetricTotal(latest, null, null);
    }
    return new AdminStatsHistoryService.StatsMetricTotal(
        latest, current - baseline, GrowthMath.percent(current, baseline));
  }
}
