package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.common.model.period.PeriodRanges;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryResponse;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

/** Selects and ranks repositories for Top repositories badges. */
final class TopRepositoriesAssembler {
  private static final Map<BadgeMetric, ToLongFunction<Repository>> CATALOG_RANK =
      new EnumMap<>(BadgeMetric.class);
  private static final Map<BadgeMetric, ToLongFunction<TrafficTotals>> TRAFFIC_RANK =
      new EnumMap<>(BadgeMetric.class);

  static {
    CATALOG_RANK.put(BadgeMetric.STARS, repo -> (long) repo.stars());
    CATALOG_RANK.put(BadgeMetric.FORKS, repo -> (long) repo.forks());
    CATALOG_RANK.put(
        BadgeMetric.WATCHERS,
        repo -> repo.watchers() == null ? Long.MIN_VALUE : repo.watchers().longValue());
    CATALOG_RANK.put(BadgeMetric.UNIQUE_CONTRIBUTORS, repo -> (long) repo.contributors());

    TRAFFIC_RANK.put(BadgeMetric.VIEWS, TrafficTotals::views);
    TRAFFIC_RANK.put(BadgeMetric.VISITORS, TrafficTotals::uniqueVisitors);
    TRAFFIC_RANK.put(BadgeMetric.CLONES, TrafficTotals::clones);
    TRAFFIC_RANK.put(BadgeMetric.UNIQUE_CLONERS, TrafficTotals::uniqueCloners);
  }

  private final StatsReadService stats;
  private final TrafficReadService traffic;
  private final BadgePublicFilter publicFilter;
  private final Clock clock;

  TopRepositoriesAssembler(
      StatsReadService stats,
      TrafficReadService traffic,
      BadgePublicFilter publicFilter,
      Clock clock) {
    this.stats = stats;
    this.traffic = traffic;
    this.publicFilter = publicFilter;
    this.clock = clock;
  }

  List<TopRepoItem> assemble(
      List<Repository> candidates,
      TopRepositoriesConfig config,
      Period period,
      boolean publicProjection) {
    List<Repository> filtered = filterCandidates(candidates, config, publicProjection);
    String periodWire = BadgePeriods.wire(period);
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    var range = PeriodRanges.resolve(period, today, null);
    Map<Long, List<ChartPoint>> sparks = new HashMap<>();

    if (config.selectionMode() == TopRepositoriesConfig.SelectionMode.MANUAL) {
      return manualSelection(filtered, config, periodWire, sparks);
    }

    Map<Long, Long> rankValues = rankValues(filtered, config, range);
    if (config.showMiniCharts()) {
      fillSparks(filtered, rankValues, periodWire, sparks);
    }
    Comparator<Repository> order =
        Comparator.comparing((Repository r) -> rankValues.getOrDefault(r.id(), Long.MIN_VALUE))
            .reversed()
            .thenComparing(Repository::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparingLong(Repository::id);
    return filtered.stream()
        .filter(r -> rankValues.containsKey(r.id()))
        .sorted(order)
        .limit(config.count())
        .map(r -> toTopItem(r, config, rankValues, sparks))
        .toList();
  }

  private List<Repository> filterCandidates(
      List<Repository> candidates, TopRepositoriesConfig config, boolean publicProjection) {
    List<Repository> filtered = new ArrayList<>();
    for (Repository repo : candidates) {
      if (config.excludeArchived() && repo.archived()) {
        continue;
      }
      if (config.excludeForks() && repo.fork()) {
        continue;
      }
      filtered.add(repo);
    }
    if (!publicProjection) {
      return filtered;
    }
    filtered = publicFilter.filterForMetric(filtered, BadgeMetric.STARS);
    return publicFilter.filterForMetric(filtered, config.rankBy());
  }

  private List<TopRepoItem> manualSelection(
      List<Repository> filtered,
      TopRepositoriesConfig config,
      String periodWire,
      Map<Long, List<ChartPoint>> sparks) {
    Map<Long, Repository> byId = new HashMap<>();
    for (Repository repo : filtered) {
      byId.put(repo.id(), repo);
    }
    if (config.showMiniCharts()) {
      for (Long id : config.repositoryIds()) {
        Repository repo = byId.get(id);
        if (repo == null) {
          continue;
        }
        StatsHistoryResponse history = stats.repositoryHistoryResponse(repo.id(), periodWire);
        sparks.put(repo.id(), BadgeKpiResolver.statsSparkline(BadgeMetric.STARS, history.points()));
      }
    }
    Map<Long, Long> rankValues = Map.of();
    List<TopRepoItem> items = new ArrayList<>();
    for (Long id : config.repositoryIds()) {
      Repository repo = byId.get(id);
      if (repo == null) {
        continue;
      }
      items.add(toTopItem(repo, config, rankValues, sparks));
      if (items.size() >= config.count()) {
        break;
      }
    }
    return items;
  }

  private Map<Long, Long> rankValues(
      List<Repository> filtered,
      TopRepositoriesConfig config,
      com.kholodilin.repogrowth.common.model.period.DateRange range) {
    BadgeMetric rankBy = config.rankBy();
    if (rankBy == BadgeMetric.STARS_GAINED) {
      return starsGainedRanks(filtered, range);
    }
    ToLongFunction<TrafficTotals> trafficReader = TRAFFIC_RANK.get(rankBy);
    if (trafficReader != null) {
      return trafficRanks(filtered, range, trafficReader);
    }
    ToLongFunction<Repository> catalogReader =
        CATALOG_RANK.getOrDefault(rankBy, repo -> (long) repo.stars());
    return catalogRanks(filtered, catalogReader, rankBy);
  }

  private static Map<Long, Long> catalogRanks(
      List<Repository> filtered, ToLongFunction<Repository> reader, BadgeMetric rankBy) {
    Map<Long, Long> rankValues = new HashMap<>();
    for (Repository repo : filtered) {
      long value = reader.applyAsLong(repo);
      if (rankBy == BadgeMetric.WATCHERS && value == Long.MIN_VALUE) {
        continue;
      }
      rankValues.put(repo.id(), value);
    }
    return rankValues;
  }

  private Map<Long, Long> starsGainedRanks(
      List<Repository> filtered, com.kholodilin.repogrowth.common.model.period.DateRange range) {
    List<RepositoryStatDay> start =
        stats.latestTrackedDailyStatsOnOrBefore(range.from().minusDays(1));
    Map<Long, Integer> startStars = new HashMap<>();
    for (RepositoryStatDay day : start) {
      startStars.put(day.repositoryId(), day.stars());
    }
    Map<Long, Long> rankValues = new HashMap<>();
    for (Repository repo : filtered) {
      Integer before = startStars.get(repo.id());
      if (before == null) {
        continue;
      }
      rankValues.put(repo.id(), (long) repo.stars() - before);
    }
    return rankValues;
  }

  private Map<Long, Long> trafficRanks(
      List<Repository> filtered,
      com.kholodilin.repogrowth.common.model.period.DateRange range,
      ToLongFunction<TrafficTotals> reader) {
    Map<Long, Long> rankValues = new HashMap<>();
    for (Repository repo : filtered) {
      TrafficTotals totals = traffic.totalsInRange(repo.id(), range.from(), range.to());
      rankValues.put(repo.id(), reader.applyAsLong(totals));
    }
    return rankValues;
  }

  private void fillSparks(
      List<Repository> filtered,
      Map<Long, Long> rankValues,
      String periodWire,
      Map<Long, List<ChartPoint>> sparks) {
    for (Repository repo : filtered) {
      if (!rankValues.containsKey(repo.id())) {
        continue;
      }
      StatsHistoryResponse history = stats.repositoryHistoryResponse(repo.id(), periodWire);
      sparks.put(repo.id(), BadgeKpiResolver.statsSparkline(BadgeMetric.STARS, history.points()));
    }
  }

  private static TopRepoItem toTopItem(
      Repository repo,
      TopRepositoriesConfig config,
      Map<Long, Long> rankValues,
      Map<Long, List<ChartPoint>> sparks) {
    Long selected = rankValues.get(repo.id());
    if (selected == null && config.rankBy() == BadgeMetric.STARS) {
      selected = (long) repo.stars();
    }
    return new TopRepoItem(
        repo.id(),
        repo.name(),
        repo.description() == null ? "" : repo.description(),
        repo.language() == null ? "" : repo.language(),
        LanguageColors.color(repo.language()),
        repo.stars(),
        repo.forks(),
        selected,
        config.rankBy().label(),
        sparks.getOrDefault(repo.id(), List.of()));
  }
}
