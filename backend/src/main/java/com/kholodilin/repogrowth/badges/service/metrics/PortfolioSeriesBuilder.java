package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.common.model.period.PeriodRanges;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/** Builds portfolio growth chart series for stats and traffic metrics. */
final class PortfolioSeriesBuilder {
  private static final Map<BadgeMetric, Function<RepositoryStatDay, Long>> STATS_DAY =
      new EnumMap<>(BadgeMetric.class);
  private static final Map<
          BadgeMetric, Function<com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals, Long>>
      TRAFFIC_DAY = new EnumMap<>(BadgeMetric.class);

  static {
    STATS_DAY.put(BadgeMetric.FORKS, day -> (long) day.forks());
    STATS_DAY.put(BadgeMetric.WATCHERS, day -> (long) day.watchers());
    STATS_DAY.put(BadgeMetric.UNIQUE_CONTRIBUTORS, day -> (long) day.contributors());
    STATS_DAY.put(BadgeMetric.STARS, day -> (long) day.stars());

    TRAFFIC_DAY.put(
        BadgeMetric.VISITORS,
        com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals::uniqueVisitors);
    TRAFFIC_DAY.put(
        BadgeMetric.CLONES, com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals::clones);
    TRAFFIC_DAY.put(
        BadgeMetric.UNIQUE_CLONERS,
        com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals::uniqueCloners);
    TRAFFIC_DAY.put(
        BadgeMetric.VIEWS, com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals::views);
  }

  private final StatsReadService stats;
  private final TrafficReadService traffic;
  private final BadgePublicFilter publicFilter;
  private final Clock clock;

  PortfolioSeriesBuilder(
      StatsReadService stats,
      TrafficReadService traffic,
      BadgePublicFilter publicFilter,
      Clock clock) {
    this.stats = stats;
    this.traffic = traffic;
    this.publicFilter = publicFilter;
    this.clock = clock;
  }

  PortfolioSeries build(
      List<Repository> scoped, Period period, PortfolioGrowthConfig.Mode mode, BadgeMetric metric) {
    if (scoped.isEmpty()) {
      return PortfolioSeries.empty();
    }
    BadgeMetric effective = metric == null ? BadgeMetric.STARS : metric;
    if (effective.isTraffic()) {
      return trafficSeries(scoped, period, mode, effective);
    }
    if (effective.isStats()) {
      return statsSeries(scoped, period, mode, effective);
    }
    if (effective == BadgeMetric.REPOSITORIES) {
      return new PortfolioSeries(List.of(), (long) scoped.size(), null);
    }
    return PortfolioSeries.empty();
  }

  private PortfolioSeries statsSeries(
      List<Repository> scoped, Period period, PortfolioGrowthConfig.Mode mode, BadgeMetric metric) {
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    List<Long> scopedIds = publicFilter.ids(scoped);
    Set<Long> ids = new HashSet<>(scopedIds);
    LocalDate earliest = resolveStatsEarliest(period, today, scopedIds);
    var range = PeriodRanges.resolve(period, today, earliest);
    List<RepositoryStatDay> days = stats.trackedDailyStats(range.from(), range.to());
    TreeMap<LocalDate, Long> totals = new TreeMap<>();
    Map<LocalDate, Set<Long>> observed = new HashMap<>();
    Function<RepositoryStatDay, Long> reader =
        STATS_DAY.getOrDefault(metric, day -> (long) day.stars());
    for (RepositoryStatDay day : days) {
      if (!ids.contains(day.repositoryId())) {
        continue;
      }
      totals.merge(day.date(), reader.apply(day), Long::sum);
      observed.computeIfAbsent(day.date(), d -> new HashSet<>()).add(day.repositoryId());
    }
    PortfolioGrowthAggregator.Series series =
        PortfolioGrowthAggregator.aggregate(totals, observed, ids.size(), period, mode);
    return new PortfolioSeries(series.points(), series.total(), series.gained());
  }

  private LocalDate resolveStatsEarliest(Period period, LocalDate today, List<Long> scopedIds) {
    if (!period.allTime()) {
      return null;
    }
    LocalDate earliest = null;
    for (Long repositoryId : scopedIds) {
      LocalDate repoEarliest = stats.earliestDailyStatsDate(repositoryId).orElse(null);
      if (repoEarliest != null && (earliest == null || repoEarliest.isBefore(earliest))) {
        earliest = repoEarliest;
      }
    }
    return earliest == null ? today : earliest;
  }

  private PortfolioSeries trafficSeries(
      List<Repository> scoped, Period period, PortfolioGrowthConfig.Mode mode, BadgeMetric metric) {
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    Set<String> names = repositoryNames(scoped);
    if (names.isEmpty()) {
      return PortfolioSeries.empty();
    }
    LocalDate earliest =
        period.allTime() ? traffic.earliestTrackedTrafficDate().orElse(today) : null;
    var range = PeriodRanges.resolve(period, today, earliest);
    TreeMap<LocalDate, Long> totals = new TreeMap<>();
    Map<LocalDate, Set<String>> observed = new HashMap<>();
    Function<com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals, Long> reader =
        TRAFFIC_DAY.getOrDefault(
            metric, com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals::views);
    for (var day : traffic.dailyByRepository(range.from(), range.to())) {
      if (!names.contains(day.fullName())) {
        continue;
      }
      totals.merge(day.date(), reader.apply(day), Long::sum);
      observed.computeIfAbsent(day.date(), d -> new HashSet<>()).add(day.fullName());
    }
    TreeMap<LocalDate, Long> complete = completeTrafficDays(totals, observed, names.size());
    PortfolioGrowthAggregator.Series series =
        PortfolioGrowthAggregator.aggregateTrafficIncrements(complete, period, mode);
    return new PortfolioSeries(series.points(), series.total(), series.gained());
  }

  private static Set<String> repositoryNames(List<Repository> scoped) {
    Set<String> names = new HashSet<>();
    for (Repository repo : scoped) {
      if (repo.fullName() != null && !repo.fullName().isBlank()) {
        names.add(repo.fullName());
      }
    }
    return names;
  }

  private static TreeMap<LocalDate, Long> completeTrafficDays(
      TreeMap<LocalDate, Long> totals, Map<LocalDate, Set<String>> observed, int expected) {
    TreeMap<LocalDate, Long> complete = new TreeMap<>();
    for (var entry : totals.entrySet()) {
      if (observed.getOrDefault(entry.getKey(), Set.of()).size() != expected) {
        continue;
      }
      complete.put(entry.getKey(), entry.getValue());
    }
    return complete;
  }

  record PortfolioSeries(List<ChartPoint> points, Long total, Long gained) {
    static PortfolioSeries empty() {
      return new PortfolioSeries(List.of(), null, null);
    }
  }
}
