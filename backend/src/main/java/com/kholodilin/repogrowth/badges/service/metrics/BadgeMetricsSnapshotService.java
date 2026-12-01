package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.model.kpi.DataStatus;
import com.kholodilin.repogrowth.common.model.kpi.KpiValue;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.common.model.period.PeriodRanges;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.service.StatsKpiResponse;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryPoint;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryResponse;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficKpiResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyHistoryResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyPoint;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

@Service
public class BadgeMetricsSnapshotService {
  private final RepositoryService repositories;
  private final StatsReadService stats;
  private final TrafficReadService traffic;
  private final BadgePublicFilter publicFilter;
  private final Clock clock;

  public BadgeMetricsSnapshotService(
      RepositoryService repositories,
      StatsReadService stats,
      TrafficReadService traffic,
      BadgePublicFilter publicFilter,
      Clock clock) {
    this.repositories = repositories;
    this.stats = stats;
    this.traffic = traffic;
    this.publicFilter = publicFilter;
    this.clock = clock;
  }

  public BadgeMetricsSnapshot build(
      BadgeType type,
      BadgeConfig config,
      BadgeTheme theme,
      Period period,
      long ownerId,
      Long repositoryId,
      long profileViews,
      boolean publicProjection) {
    GitHubOwner owner = repositories.owner(ownerId);
    List<Repository> ownerRepos =
        repositories.list(false).stream().filter(r -> r.ownerId() == ownerId).toList();
    List<Repository> scoped =
        publicProjection ? publicFilter.filterDashboard(ownerRepos) : ownerRepos;
    String periodWire = BadgePeriods.wire(period);
    String repoName = null;
    if (repositoryId != null) {
      Repository repo = repositories.get(repositoryId);
      repoName = repo.name();
      if (publicProjection && !publicFilter.allowsDashboard(repositoryId)) {
        scoped = List.of();
      }
    }

    Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics = new EnumMap<>(BadgeMetric.class);
    Map<BadgeMetric, List<ChartPoint>> sparklines = new EnumMap<>(BadgeMetric.class);
    List<ChartPoint> portfolioPoints = List.of();
    Long portfolioTotal = null;
    Long portfolioGained = null;
    List<TopRepoItem> top = List.of();
    int topScopeCount = 0;

    switch (config) {
      case ProfileBadgeConfig c -> {
        fillOwnerMetrics(
            metrics, sparklines, c.metrics(), ownerId, scoped, periodWire, c, publicProjection);
        if (c.includeProfileViews()) {
          metrics.put(
              BadgeMetric.PROFILE_VIEWS, BadgeMetricsSnapshot.MetricValue.of(profileViews, null));
        }
      }
      case RepositoryBadgeConfig c -> {
        if (repositoryId == null) {
          break;
        }
        boolean allow = !publicProjection || publicFilter.allowsDashboard(repositoryId);
        if (allow) {
          fillRepositoryMetrics(
              metrics,
              sparklines,
              c.metrics(),
              repositoryId,
              periodWire,
              c.showMiniCharts(),
              publicProjection);
        }
      }
      case PortfolioGrowthConfig c -> {
        PortfolioSeries series = portfolioSeries(scoped, period, c.mode(), c.metric());
        portfolioPoints = series.points();
        portfolioTotal = series.total();
        portfolioGained = series.gained();
      }
      case TopRepositoriesConfig c -> {
        List<Repository> candidates =
            publicProjection ? publicFilter.filterDashboard(ownerRepos) : ownerRepos;
        topScopeCount = candidates.size();
        top = topRepositories(candidates, c, period, publicProjection);
      }
      case ViewCounterConfig ignored ->
          metrics.put(
              BadgeMetric.PROFILE_VIEWS, BadgeMetricsSnapshot.MetricValue.of(profileViews, null));
    }

    return new BadgeMetricsSnapshot(
        type,
        theme,
        period,
        owner.login(),
        repoName,
        config,
        metrics,
        sparklines,
        portfolioPoints,
        portfolioTotal,
        portfolioGained,
        top,
        topScopeCount,
        profileViews,
        publicProjection);
  }

  private void fillOwnerMetrics(
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      List<BadgeMetric> requested,
      long ownerId,
      List<Repository> scoped,
      String periodWire,
      ProfileBadgeConfig config,
      boolean publicProjection) {
    List<Long> ids = publicFilter.ids(scoped);
    StatsKpiResponse statsKpi = ids.isEmpty() ? null : stats.ownerKpi(ownerId, ids, periodWire);
    List<Repository> trafficScoped =
        publicProjection ? publicFilter.filterForMetric(scoped, BadgeMetric.VIEWS) : scoped;
    List<Long> trafficIds = publicFilter.ids(trafficScoped);
    TrafficKpiResponse trafficKpi =
        trafficIds.isEmpty() ? null : traffic.ownerKpi(ownerId, trafficIds, periodWire);
    StatsHistoryResponse statsHistory =
        config.showMiniCharts() && !ids.isEmpty()
            ? stats.ownerHistoryResponse(ownerId, ids, periodWire)
            : null;
    DailyHistoryResponse trafficHistory =
        config.showMiniCharts() && !trafficIds.isEmpty()
            ? traffic.ownerDailyHistory(ownerId, trafficIds, periodWire)
            : null;

    for (BadgeMetric metric : requested) {
      putMetric(metrics, metric, statsKpi, trafficKpi, ids.size());
      if (config.showMiniCharts()) {
        putSparkline(sparklines, metric, statsHistory, trafficHistory);
      }
    }
    if (requested.contains(BadgeMetric.REPOSITORIES)) {
      metrics.put(
          BadgeMetric.REPOSITORIES,
          BadgeMetricsSnapshot.MetricValue.of((long) scoped.size(), null));
    }
  }

  private void fillRepositoryMetrics(
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      List<BadgeMetric> requested,
      long repositoryId,
      String periodWire,
      boolean miniCharts,
      boolean publicProjection) {
    StatsKpiResponse statsKpi = stats.repositoryKpi(repositoryId, periodWire);
    boolean trafficAllowed = !publicProjection || publicFilter.allowsTraffic(repositoryId);
    TrafficKpiResponse trafficKpi =
        trafficAllowed ? traffic.repositoryKpi(repositoryId, periodWire) : null;
    StatsHistoryResponse statsHistory =
        miniCharts ? stats.repositoryHistoryResponse(repositoryId, periodWire) : null;
    DailyHistoryResponse trafficHistory =
        miniCharts && trafficAllowed ? traffic.dailyHistory(repositoryId, periodWire) : null;
    for (BadgeMetric metric : requested) {
      if (metric.isTraffic() && !trafficAllowed) {
        metrics.put(metric, BadgeMetricsSnapshot.MetricValue.absent());
        continue;
      }
      putMetric(metrics, metric, statsKpi, trafficKpi, 1);
      if (miniCharts) {
        putSparkline(sparklines, metric, statsHistory, trafficHistory);
      }
    }
  }

  private void putMetric(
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
    KpiValue kpi = resolveKpi(metric, statsKpi, trafficKpi);
    metrics.put(metric, fromKpi(kpi));
  }

  private static KpiValue resolveKpi(
      BadgeMetric metric, StatsKpiResponse statsKpi, TrafficKpiResponse trafficKpi) {
    return switch (metric) {
      case STARS -> statsKpi == null ? null : statsKpi.metrics().stars();
      case FORKS -> statsKpi == null ? null : statsKpi.metrics().forks();
      case WATCHERS -> statsKpi == null ? null : statsKpi.metrics().watchers();
      case UNIQUE_CONTRIBUTORS -> statsKpi == null ? null : statsKpi.metrics().contributors();
      case VIEWS -> trafficKpi == null ? null : trafficKpi.metrics().views();
      case VISITORS -> trafficKpi == null ? null : trafficKpi.metrics().visitors();
      case UNIQUE_CLONERS -> trafficKpi == null ? null : trafficKpi.metrics().uniqueCloners();
      default -> null;
    };
  }

  private static BadgeMetricsSnapshot.MetricValue fromKpi(KpiValue kpi) {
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

  private void putSparkline(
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

  private static List<ChartPoint> statsSparkline(
      BadgeMetric metric, List<StatsHistoryPoint> points) {
    List<ChartPoint> out = new ArrayList<>();
    for (StatsHistoryPoint point : points) {
      Integer value =
          switch (metric) {
            case STARS -> point.stars();
            case FORKS -> point.forks();
            case WATCHERS -> point.watchers();
            case UNIQUE_CONTRIBUTORS -> point.contributors();
            default -> null;
          };
      if (value != null) {
        out.add(new ChartPoint(point.date(), value.longValue()));
      }
    }
    return out;
  }

  private static List<ChartPoint> trafficSparkline(BadgeMetric metric, List<DailyPoint> points) {
    List<ChartPoint> out = new ArrayList<>();
    for (DailyPoint point : points) {
      Long value =
          switch (metric) {
            case VIEWS -> point.views();
            case VISITORS -> point.visitors();
            case UNIQUE_CLONERS -> point.uniqueCloners();
            default -> null;
          };
      if (value != null) {
        out.add(new ChartPoint(point.date(), value));
      }
    }
    return out;
  }

  private PortfolioSeries portfolioSeries(
      List<Repository> scoped,
      Period period,
      PortfolioGrowthConfig.Mode mode,
      BadgeMetric metric) {
    if (scoped.isEmpty()) {
      return new PortfolioSeries(List.of(), null, null);
    }
    BadgeMetric effective = metric == null ? BadgeMetric.STARS : metric;
    if (effective.isTraffic()) {
      return portfolioTrafficSeries(scoped, period, mode, effective);
    }
    return portfolioStatsSeries(scoped, period, mode, effective);
  }

  private PortfolioSeries portfolioStatsSeries(
      List<Repository> scoped,
      Period period,
      PortfolioGrowthConfig.Mode mode,
      BadgeMetric metric) {
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    List<Long> scopedIds = publicFilter.ids(scoped);
    Set<Long> ids = new HashSet<>(scopedIds);
    LocalDate earliest = null;
    if (period.allTime()) {
      // PeriodRanges ALL collapses to today when earliest is null — resolve real history start.
      for (Long repositoryId : scopedIds) {
        LocalDate repoEarliest = stats.earliestDailyStatsDate(repositoryId).orElse(null);
        if (repoEarliest != null && (earliest == null || repoEarliest.isBefore(earliest))) {
          earliest = repoEarliest;
        }
      }
      if (earliest == null) {
        earliest = today;
      }
    }
    var range = PeriodRanges.resolve(period, today, earliest);
    LocalDate from = range.from();
    LocalDate to = range.to();
    List<RepositoryStatDay> days = stats.trackedDailyStats(from, to);
    TreeMap<LocalDate, Long> totals = new TreeMap<>();
    Map<LocalDate, Set<Long>> observed = new HashMap<>();
    for (RepositoryStatDay day : days) {
      if (!ids.contains(day.repositoryId())) {
        continue;
      }
      totals.merge(day.date(), statsDayValue(day, metric), Long::sum);
      observed.computeIfAbsent(day.date(), d -> new HashSet<>()).add(day.repositoryId());
    }
    return buildPortfolioSeries(totals, observed, ids.size(), mode, false);
  }

  private PortfolioSeries portfolioTrafficSeries(
      List<Repository> scoped,
      Period period,
      PortfolioGrowthConfig.Mode mode,
      BadgeMetric metric) {
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    Set<String> names = new HashSet<>();
    for (Repository repo : scoped) {
      if (repo.fullName() != null && !repo.fullName().isBlank()) {
        names.add(repo.fullName());
      }
    }
    if (names.isEmpty()) {
      return new PortfolioSeries(List.of(), null, null);
    }
    LocalDate earliest = null;
    if (period.allTime()) {
      earliest = traffic.earliestTrackedTrafficDate().orElse(today);
    }
    var range = PeriodRanges.resolve(period, today, earliest);
    TreeMap<LocalDate, Long> totals = new TreeMap<>();
    Map<LocalDate, Set<String>> observed = new HashMap<>();
    for (var day : traffic.dailyByRepository(range.from(), range.to())) {
      if (!names.contains(day.fullName())) {
        continue;
      }
      totals.merge(day.date(), trafficDayValue(day, metric), Long::sum);
      observed.computeIfAbsent(day.date(), d -> new HashSet<>()).add(day.fullName());
    }
    TreeMap<LocalDate, Long> complete = new TreeMap<>();
    for (var entry : totals.entrySet()) {
      if (observed.getOrDefault(entry.getKey(), Set.of()).size() != names.size()) {
        continue;
      }
      complete.put(entry.getKey(), entry.getValue());
    }
    // Traffic rows are already daily increments — TOTAL accumulates; GAINED keeps daily values.
    if (mode == PortfolioGrowthConfig.Mode.TOTAL_STARS) {
      TreeMap<LocalDate, Long> cumulative = new TreeMap<>();
      long running = 0L;
      for (var entry : complete.entrySet()) {
        running += entry.getValue();
        cumulative.put(entry.getKey(), running);
      }
      return buildPortfolioSeries(cumulative, null, 0, mode, true);
    }
    return buildPortfolioSeries(complete, null, 0, mode, true);
  }

  private static long statsDayValue(RepositoryStatDay day, BadgeMetric metric) {
    return switch (metric) {
      case FORKS -> day.forks();
      case WATCHERS -> day.watchers();
      case UNIQUE_CONTRIBUTORS -> day.contributors();
      default -> day.stars();
    };
  }

  private static long trafficDayValue(
      com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals day, BadgeMetric metric) {
    return switch (metric) {
      case VISITORS -> day.uniqueVisitors();
      case CLONES -> day.clones();
      case UNIQUE_CLONERS -> day.uniqueCloners();
      default -> day.views();
    };
  }

  private static PortfolioSeries buildPortfolioSeries(
      TreeMap<LocalDate, Long> totals,
      Map<LocalDate, Set<Long>> observed,
      int scopedCount,
      PortfolioGrowthConfig.Mode mode,
      boolean trafficDaily) {
    List<ChartPoint> points = new ArrayList<>();
    Long previous = null;
    long gained = 0L;
    boolean anyGain = false;
    for (var entry : totals.entrySet()) {
      // Incomplete portfolio days stay omitted (missing ≠ zero).
      if (observed != null
          && observed.getOrDefault(entry.getKey(), Set.of()).size() != scopedCount) {
        continue;
      }
      long total = entry.getValue();
      if (mode == PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY) {
        if (trafficDaily) {
          points.add(new ChartPoint(entry.getKey(), total));
          if (total > 0) {
            gained += total;
            anyGain = true;
          }
        } else if (previous != null) {
          long delta = total - previous;
          points.add(new ChartPoint(entry.getKey(), delta));
          gained += Math.max(0L, delta);
          anyGain = true;
        }
      } else {
        points.add(new ChartPoint(entry.getKey(), total));
      }
      if (previous != null) {
        long delta = total - previous;
        if (mode == PortfolioGrowthConfig.Mode.TOTAL_STARS) {
          gained += Math.max(0L, delta);
          anyGain = true;
        }
      } else if (mode == PortfolioGrowthConfig.Mode.TOTAL_STARS && trafficDaily && total > 0) {
        // First cumulative traffic point is itself the period gain so far.
        gained += total;
        anyGain = true;
      }
      previous = total;
    }
    Long total = points.isEmpty() ? null : previous;
    Long gainedValue = anyGain ? gained : null;
    if (mode == PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY) {
      total = points.stream().mapToLong(ChartPoint::value).filter(v -> v > 0).sum();
      if (points.isEmpty()) {
        total = null;
      }
    }
    return new PortfolioSeries(points, total, gainedValue);
  }

  private List<TopRepoItem> topRepositories(
      List<Repository> candidates,
      TopRepositoriesConfig config,
      Period period,
      boolean publicProjection) {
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
    if (config.rankBy().requiresTrafficPublication() && publicProjection) {
      filtered = publicFilter.filterForMetric(filtered, config.rankBy());
    }
    String periodWire = BadgePeriods.wire(period);
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    var range = PeriodRanges.resolve(period, today, null);

    Map<Long, Long> rankValues = new HashMap<>();
    Map<Long, List<ChartPoint>> sparks = new HashMap<>();
    if (config.selectionMode() == TopRepositoriesConfig.SelectionMode.MANUAL) {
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
          sparks.put(repo.id(), statsSparkline(BadgeMetric.STARS, history.points()));
        }
      }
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

    switch (config.rankBy()) {
      case STARS -> {
        for (Repository repo : filtered) {
          rankValues.put(repo.id(), (long) repo.stars());
        }
      }
      case FORKS -> {
        for (Repository repo : filtered) {
          rankValues.put(repo.id(), (long) repo.forks());
        }
      }
      case WATCHERS -> {
        for (Repository repo : filtered) {
          Integer watchers = repo.watchers();
          if (watchers != null) {
            rankValues.put(repo.id(), watchers.longValue());
          }
        }
      }
      case UNIQUE_CONTRIBUTORS -> {
        for (Repository repo : filtered) {
          rankValues.put(repo.id(), (long) repo.contributors());
        }
      }
      case STARS_GAINED -> {
        List<RepositoryStatDay> start =
            stats.latestTrackedDailyStatsOnOrBefore(range.from().minusDays(1));
        Map<Long, Integer> startStars = new HashMap<>();
        for (RepositoryStatDay day : start) {
          startStars.put(day.repositoryId(), day.stars());
        }
        for (Repository repo : filtered) {
          Integer before = startStars.get(repo.id());
          if (before == null) {
            continue;
          }
          rankValues.put(repo.id(), (long) repo.stars() - before);
        }
      }
      case VIEWS, VISITORS, CLONES, UNIQUE_CLONERS -> {
        for (Repository repo : filtered) {
          TrafficTotals totals = traffic.totalsInRange(repo.id(), range.from(), range.to());
          long value =
              switch (config.rankBy()) {
                case VIEWS -> totals.views();
                case VISITORS -> totals.uniqueVisitors();
                case CLONES -> totals.clones();
                case UNIQUE_CLONERS -> totals.uniqueCloners();
                default -> 0L;
              };
          rankValues.put(repo.id(), value);
        }
      }
      default -> {
        for (Repository repo : filtered) {
          rankValues.put(repo.id(), (long) repo.stars());
        }
      }
    }

    if (config.showMiniCharts()) {
      for (Repository repo : filtered) {
        if (!rankValues.containsKey(repo.id())) {
          continue;
        }
        StatsHistoryResponse history = stats.repositoryHistoryResponse(repo.id(), periodWire);
        sparks.put(repo.id(), statsSparkline(BadgeMetric.STARS, history.points()));
      }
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

  private TopRepoItem toTopItem(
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

  private record PortfolioSeries(List<ChartPoint> points, Long total, Long gained) {}
}
