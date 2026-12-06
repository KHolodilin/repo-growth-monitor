package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositorySignals;
import com.kholodilin.repogrowth.catalog.model.RepositoryVisibility;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.model.CollectionRunStatus;
import com.kholodilin.repogrowth.collection.service.CollectionTrafficProbe;
import com.kholodilin.repogrowth.common.api.PeriodParser;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.ActiveCollection;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.CollectionWarning;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.DashboardState;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.DashboardSummary;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.Highlights;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.JobStatus;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PortfolioStats;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.RepositoryRow;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.StarsMetric;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.StatsPoint;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.TrafficLeader;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.TrafficPoint;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.traffic.model.MetricValue;
import com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals;
import com.kholodilin.repogrowth.traffic.model.RepositoryPeriodTotals;
import com.kholodilin.repogrowth.traffic.model.TrafficCoverage;
import com.kholodilin.repogrowth.traffic.model.TrafficNotice;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.AdminTrafficService;
import com.kholodilin.repogrowth.traffic.service.TrafficCompleteness;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PortfolioDashboardService {

  private static final Logger log = LoggerFactory.getLogger(PortfolioDashboardService.class);

  private final RepositoryService repositoryService;
  private final TrafficReadService trafficReads;
  private final StatsReadService stats;
  private final CollectionTrafficProbe collections;
  private final ActivityClassifier activityClassifier;
  private final RepositoryHealthService healthService;
  private final PortfolioHighlightsService highlightsService;
  private final PlanningWindow planningWindow;
  private final PublicationAccess publication;
  private final Clock clock;

  public PortfolioDashboardService(
      RepositoryService repositoryService,
      TrafficReadService trafficReads,
      StatsReadService stats,
      CollectionTrafficProbe collections,
      ActivityClassifier activityClassifier,
      RepositoryHealthService healthService,
      PortfolioHighlightsService highlightsService,
      PlanningWindow planningWindow,
      PublicationAccess publication,
      Clock clock) {
    this.repositoryService = repositoryService;
    this.trafficReads = trafficReads;
    this.stats = stats;
    this.collections = collections;
    this.activityClassifier = activityClassifier;
    this.healthService = healthService;
    this.highlightsService = highlightsService;
    this.planningWindow = planningWindow;
    this.publication = publication;
    this.clock = clock;
  }

  public ScopedDashboard dashboard(
      String periodParam, String ownerLogin, boolean includePrivate, Set<Long> administeredOwners) {
    LocalDate today = LocalDate.now(clock);
    DashboardPeriod period =
        DashboardPeriod.of(
            PeriodParser.parse(periodParam),
            today,
            trafficReads.earliestTrackedTrafficDate().orElse(null));
    List<Repository> tracked = visibleTracked(repositoryService.tracked(), includePrivate);
    if (ownerLogin != null && !ownerLogin.isBlank()) {
      String needle = ownerLogin.trim().toLowerCase(Locale.ROOT) + "/";
      tracked =
          tracked.stream()
              .filter(repository ->
                  repository.fullName() != null
                      && repository.fullName().toLowerCase(Locale.ROOT).startsWith(needle))
              .toList();
    }
    return dashboardForRepositories(period, tracked, includePrivate, administeredOwners);
  }

  public record ScopedDashboard(DashboardResponse response, Set<Long> collectionRepositoryIds) {}

  /**
   * Portfolio KPIs over an explicit repository set (personal membership cabinets, view-only). Does
   * not fall back to install-wide {@code repository.tracking_enabled} (admin Collect).
   */
  public DashboardResponse dashboardForRepositories(
      String periodParam, List<Repository> tracked, Set<Long> administeredOwners) {
    LocalDate today = LocalDate.now(clock);
    DashboardPeriod period =
        DashboardPeriod.of(
            PeriodParser.parse(periodParam),
            today,
            trafficReads.earliestTrackedTrafficDate().orElse(null));
    return dashboardForRepositories(period, tracked, true, administeredOwners).response();
  }

  private ScopedDashboard dashboardForRepositories(
      DashboardPeriod period,
      List<Repository> tracked,
      boolean includePrivate,
      Set<Long> administeredOwners) {
    if (tracked.isEmpty()) {
      return new ScopedDashboard(empty(period, DashboardState.NO_REPOSITORIES, 0, 0), Set.of());
    }
    Set<Long> collectionIds =
        tracked.stream()
            .filter(repo -> administeredOwners.contains(repo.ownerId()))
            .map(Repository::id)
            .collect(Collectors.toUnmodifiableSet());
    List<Repository> trafficTracked =
        allowedForModule(tracked, includePrivate, PublicationAccess.Module.TRAFFIC);
    List<Repository> statsTracked =
        allowedForModule(tracked, includePrivate, PublicationAccess.Module.STATS);
    Set<Long> searchIds =
        allowedForModule(tracked, includePrivate, PublicationAccess.Module.SEARCH).stream()
            .map(Repository::id)
            .collect(Collectors.toUnmodifiableSet());
    Set<Long> eventIds =
        allowedForModule(tracked, includePrivate, PublicationAccess.Module.GROWTH_EVENTS).stream()
            .map(Repository::id)
            .collect(Collectors.toUnmodifiableSet());
    List<CollectionRun> latestRuns =
        collectionIds.isEmpty()
            ? List.of()
            : collections.latestPerTrackedRepository().stream()
                .filter(run -> collectionIds.contains(run.repositoryId()))
                .toList();
    Instant lastSync = collections.latestCompletedAt(collectionIds);
    if (lastSync == null) {
      // Public freshness comes from saved analytics, never from a foreign run's completion.
      lastSync =
          trafficReads.latestSavedTrafficAt(
              tracked.stream().map(Repository::id).collect(Collectors.toSet()));
    }
    DashboardResponse response =
        trafficReads.hasTrackedTraffic()
            ? ready(
                period,
                tracked,
                trafficTracked,
                statsTracked,
                searchIds,
                eventIds,
                includePrivate,
                collectionIds,
                latestRuns,
                lastSync)
            : firstCollection(
                period,
                tracked,
                statsTracked,
                searchIds,
                eventIds,
                collectionIds,
                latestRuns,
                lastSync);
    return new ScopedDashboard(response, collectionIds);
  }

  public PortfolioSnapshot portfolio(String period, boolean includePrivate) {
    LocalDate from = fromDate(period);
    List<Repository> tracked = visibleTracked(repositoryService.tracked(), includePrivate);
    List<Repository> trafficTracked =
        allowedForModule(tracked, includePrivate, PublicationAccess.Module.TRAFFIC);
    List<Repository> statsTracked =
        allowedForModule(tracked, includePrivate, PublicationAccess.Module.STATS);
    return PortfolioSnapshotBuilder.build(
        from, tracked, trafficTracked, statsTracked, trafficReads);
  }

  private List<Repository> visibleTracked(List<Repository> tracked, boolean includePrivate) {
    if (includePrivate) {
      return tracked;
    }
    return tracked.stream()
        .filter(repository -> RepositoryVisibility.isPublic(repository.visibility()))
        .filter(
            repository -> publication.allows(repository.id(), PublicationAccess.Module.DASHBOARD))
        .toList();
  }

  private List<Repository> allowedForModule(
      List<Repository> tracked, boolean includePrivate, PublicationAccess.Module module) {
    if (includePrivate) {
      return tracked;
    }
    return tracked.stream()
        .filter(repository -> publication.allows(repository.id(), module))
        .toList();
  }

  private TrafficTotals sumVisibleTotals(
      LocalDate fromInclusive, LocalDate toInclusive, Set<Long> repositoryIds) {
    long views = 0;
    long uniqueVisitors = 0;
    long clones = 0;
    long uniqueCloners = 0;
    for (Long repositoryId : repositoryIds) {
      TrafficTotals totals = trafficReads.totalsInRange(repositoryId, fromInclusive, toInclusive);
      views += totals.views();
      uniqueVisitors += totals.uniqueVisitors();
      clones += totals.clones();
      uniqueCloners += totals.uniqueCloners();
    }
    return new TrafficTotals(views, uniqueVisitors, clones, uniqueCloners);
  }

  private DashboardResponse ready(
      DashboardPeriod period,
      List<Repository> tracked,
      List<Repository> trafficTracked,
      List<Repository> statsTracked,
      Set<Long> searchIds,
      Set<Long> eventIds,
      boolean includePrivate,
      Set<Long> collectionIds,
      List<CollectionRun> latestRuns,
      Instant lastSync) {
    Set<Long> dashboardIds = tracked.stream().map(Repository::id).collect(Collectors.toSet());
    Set<Long> trafficIds = trafficTracked.stream().map(Repository::id).collect(Collectors.toSet());
    Set<Long> statsIds = statsTracked.stream().map(Repository::id).collect(Collectors.toSet());
    // Owner-scoped Portfolio is a subset; never use the global portfolio totals shortcut.
    boolean fullPortfolio =
        includePrivate
            && tracked.size() == visibleTracked(repositoryService.tracked(), true).size();
    // Match chart honesty: incomplete Portfolio T−1 is not part of KPI totals or vs-prev.
    LocalDate end = trafficKpiEnd(trafficIds, period);
    LocalDate previousFrom = period.allTime() ? null : comparisonFrom(period, end);
    TrafficCoverage coverage = coverage(trafficIds, period.from(), end);
    TrafficCoverage previousCoverage =
        period.allTime() ? null : coverage(trafficIds, previousFrom, period.previousTo());
    TrafficTotals current =
        fullPortfolio
            ? trafficReads.portfolioTotalsInRange(period.from(), end)
            : sumVisibleTotals(period.from(), end, trafficIds);
    TrafficTotals previous =
        period.allTime()
            ? new TrafficTotals(0, 0, 0, 0)
            : fullPortfolio
                ? trafficReads.portfolioTotalsInRange(previousFrom, period.previousTo())
                : sumVisibleTotals(previousFrom, period.previousTo(), trafficIds);
    Long starsTotal =
        statsTracked.isEmpty() ? null : statsTracked.stream().mapToLong(Repository::stars).sum();
    Long starsChange =
        period.allTime() || statsIds.isEmpty()
            ? null
            : stats.starsChangeSince(period.from(), statsIds);
    List<TrafficPoint> traffic = series(period, trafficTracked);
    Map<Long, TrafficNotice> notices =
        trafficNotices(
            period,
            trafficTracked.stream().filter(repo -> collectionIds.contains(repo.id())).toList());
    Map<Long, Long> previousVisitors = previousVisitorsByRepo(period);
    Map<Long, CollectionRun> runByRepo =
        latestRuns.stream()
            .collect(
                Collectors.toMap(CollectionRun::repositoryId, run -> run, (left, right) -> left));
    Map<Long, List<CollectionJob>> jobsByRun =
        collections.findByRunIds(latestRuns.stream().map(CollectionRun::id).toList()).stream()
            .collect(Collectors.groupingBy(CollectionJob::collectionRunId));
    Map<Long, RepositoryHealthService.DiscoverabilityScore> discoverability =
        discoverabilityByRepo(tracked);
    Map<Long, RepositorySignals> signals = repositoryService.signalsFor(collectionIds);
    List<RepositoryRow> rows =
        trafficReads.totalsByTrackedRepository(period.from(), publishedEnd(period.to())).stream()
            .filter(row -> dashboardIds.contains(row.repositoryId()))
            .map(row ->
                toRow(
                    row,
                    period,
                    trafficIds.contains(row.repositoryId()),
                    statsIds.contains(row.repositoryId()),
                    previousVisitors,
                    runByRepo,
                    jobsByRun,
                    discoverability,
                    signals,
                    notices))
            .toList();
    int partialCount =
        (int)
            latestRuns.stream().filter(run -> run.status() == CollectionRunStatus.PARTIAL).count();
    return new DashboardResponse(
        period.value(),
        period.from(),
        period.to(),
        lastSync,
        DashboardState.READY,
        null,
        collectionWarning(partialCount),
        activeCollection(latestRuns),
        new DashboardSummary(
            tracked.size(),
            metric(current.views(), previous.views(), period, coverage, previousCoverage),
            metric(
                current.uniqueVisitors(),
                previous.uniqueVisitors(),
                period,
                coverage,
                previousCoverage),
            metric(
                current.uniqueCloners(),
                previous.uniqueCloners(),
                period,
                coverage,
                previousCoverage),
            new StarsMetric(starsTotal, starsChange)),
        traffic,
        rows,
        highlightsService.build(period, rows, searchIds, eventIds),
        portfolioStats(period, statsTracked));
  }

  private DashboardResponse firstCollection(
      DashboardPeriod period,
      List<Repository> tracked,
      List<Repository> statsTracked,
      Set<Long> searchIds,
      Set<Long> eventIds,
      Set<Long> collectionIds,
      List<CollectionRun> latestRuns,
      Instant lastSync) {
    Map<Long, CollectionRun> runByRepo =
        latestRuns.stream()
            .collect(
                Collectors.toMap(
                    CollectionRun::repositoryId, Function.identity(), (left, right) -> left));
    Map<Long, List<CollectionJob>> jobsByRun =
        collections.findByRunIds(latestRuns.stream().map(CollectionRun::id).toList()).stream()
            .collect(Collectors.groupingBy(CollectionJob::collectionRunId));
    Set<Long> statsIds = statsTracked.stream().map(Repository::id).collect(Collectors.toSet());
    Long starsTotal =
        statsTracked.isEmpty() ? null : statsTracked.stream().mapToLong(Repository::stars).sum();
    Map<Long, RepositoryHealthService.DiscoverabilityScore> discoverability =
        discoverabilityByRepo(tracked);
    Map<Long, RepositorySignals> signals = repositoryService.signalsFor(collectionIds);
    List<RepositoryRow> rows =
        tracked.stream()
            .map(repository -> {
              CollectionRun run = runByRepo.get(repository.id());
              List<JobStatus> jobs =
                  run == null
                      ? List.of()
                      : jobsByRun.getOrDefault(run.id(), List.of()).stream()
                          .map(PortfolioDashboardService::jobStatus)
                          .toList();
              Instant activityAt = repository.activityAt();
              return new RepositoryRow(
                  repository.id(),
                  repository.fullName(),
                  null,
                  null,
                  null,
                  statsIds.contains(repository.id()) ? repository.stars() : null,
                  statsIds.contains(repository.id()) ? repository.forks() : null,
                  null,
                  run == null ? null : run.status().name(),
                  jobs,
                  repository.archived(),
                  activityAt,
                  activityClassifier.classify(repository.archived(), activityAt).name(),
                  score(discoverability.get(repository.id())).passed(),
                  score(discoverability.get(repository.id())).total(),
                  accessible(signals.get(repository.id())),
                  trafficMissing(signals.get(repository.id())),
                  null);
            })
            .toList();
    return new DashboardResponse(
        period.value(),
        period.from(),
        period.to(),
        lastSync,
        DashboardState.FIRST_COLLECTION,
        null,
        collectionWarning(
            (int)
                latestRuns.stream()
                    .filter(run -> run.status() == CollectionRunStatus.PARTIAL)
                    .count()),
        activeCollection(latestRuns),
        new DashboardSummary(
            tracked.size(),
            new MetricValue(null, null, null, null),
            new MetricValue(null, null, null, null),
            new MetricValue(null, null, null, null),
            new StarsMetric(starsTotal, null)),
        List.of(),
        rows,
        highlightsService.build(period, rows, searchIds, eventIds),
        portfolioStats(period, statsTracked));
  }

  private static DashboardResponse empty(
      DashboardPeriod period, DashboardState state, int repositories, long stars) {
    return new DashboardResponse(
        period.value(),
        period.from(),
        period.to(),
        null,
        state,
        null,
        null,
        null,
        new DashboardSummary(
            repositories,
            new MetricValue(0, null),
            new MetricValue(0, null),
            new MetricValue(0, null),
            new StarsMetric(stars, null)),
        List.of(),
        List.of(),
        Highlights.none(),
        PortfolioStats.empty());
  }

  private Map<Long, Long> previousVisitorsByRepo(DashboardPeriod period) {
    if (period.allTime()) {
      return Map.of();
    }
    return trafficReads
        .totalsByTrackedRepository(comparisonFrom(period), period.previousTo())
        .stream()
        .collect(
            Collectors.toMap(
                RepositoryPeriodTotals::repositoryId, RepositoryPeriodTotals::uniqueVisitors));
  }

  private RepositoryRow toRow(
      RepositoryPeriodTotals row,
      DashboardPeriod period,
      boolean trafficAllowed,
      boolean statsAllowed,
      Map<Long, Long> previousVisitors,
      Map<Long, CollectionRun> runByRepo,
      Map<Long, List<CollectionJob>> jobsByRun,
      Map<Long, RepositoryHealthService.DiscoverabilityScore> discoverability,
      Map<Long, RepositorySignals> signals,
      Map<Long, TrafficNotice> notices) {
    return PortfolioRowMapper.toRow(
        row,
        period,
        trafficAllowed,
        statsAllowed,
        previousVisitors,
        runByRepo,
        jobsByRun,
        discoverability,
        signals,
        notices,
        activityClassifier,
        this::coverage,
        this::comparisonFrom,
        PortfolioDashboardService::jobStatus);
  }

  static boolean accessible(RepositorySignals signals) {
    return PortfolioRowMapper.accessible(signals);
  }

  static boolean trafficMissing(RepositorySignals signals) {
    return PortfolioRowMapper.trafficMissing(signals);
  }

  private static RepositoryHealthService.DiscoverabilityScore score(
      RepositoryHealthService.DiscoverabilityScore score) {
    return score == null ? new RepositoryHealthService.DiscoverabilityScore(null, null) : score;
  }

  private Map<Long, RepositoryHealthService.DiscoverabilityScore> discoverabilityByRepo(
      List<Repository> tracked) {
    Map<Long, RepositoryHealthService.DiscoverabilityScore> scores = new HashMap<>();
    for (Repository repository : tracked) {
      scores.put(repository.id(), healthService.discoverabilityScore(repository));
    }
    return scores;
  }

  private List<TrafficPoint> series(DashboardPeriod period, List<Repository> tracked) {
    Set<String> names = tracked.stream().map(Repository::fullName).collect(Collectors.toSet());
    Map<LocalDate, List<RepositoryDayTotals>> byDate = new TreeMap<>();
    for (RepositoryDayTotals row : trafficReads.dailyByRepository(period.from(), period.to())) {
      if (!names.contains(row.fullName())) continue;
      byDate.computeIfAbsent(row.date(), date -> new ArrayList<>()).add(row);
    }
    return portfolioSeries(
        period.from(), period.to(), LocalDate.now(clock), tracked.size(), byDate);
  }

  private PortfolioStats portfolioStats(DashboardPeriod period, List<Repository> tracked) {
    Set<Long> visibleIds = tracked.stream().map(Repository::id).collect(Collectors.toSet());
    int trackedCount = tracked.size();
    Map<LocalDate, List<RepositoryStatDay>> byDate = new TreeMap<>();
    for (RepositoryStatDay row : stats.trackedDailyStats(period.from(), period.to())) {
      if (!visibleIds.contains(row.repositoryId())) {
        continue;
      }
      byDate.computeIfAbsent(row.date(), date -> new ArrayList<>()).add(row);
    }
    List<StatsPoint> points =
        portfolioStatsSeries(
            period.from(), period.to(), LocalDate.now(clock), trackedCount, byDate);
    // Per-repo tip on or before the period end (same honesty as public owner Stats / 1d).
    // Absolute latest() would pull today's unfinished tip into a 1d window that ends yesterday.
    List<RepositoryStatDay> latest =
        stats.latestTrackedDailyStatsOnOrBefore(period.to()).stream()
            .filter(row -> visibleIds.contains(row.repositoryId()))
            .toList();
    return portfolioStats(latest, period.allTime(), trackedCount, points);
  }

  static List<TrafficPoint> portfolioSeries(
      LocalDate from,
      LocalDate to,
      LocalDate today,
      int tracked,
      Map<LocalDate, List<RepositoryDayTotals>> byDate) {
    return PortfolioSeriesMath.portfolioSeries(from, to, today, tracked, byDate);
  }

  static List<StatsPoint> portfolioStatsSeries(
      LocalDate from,
      LocalDate to,
      LocalDate today,
      int tracked,
      Map<LocalDate, List<RepositoryStatDay>> byDate) {
    return PortfolioSeriesMath.portfolioStatsSeries(from, to, today, tracked, byDate);
  }

  static PortfolioStats portfolioStats(
      List<RepositoryStatDay> latest, boolean allTime, List<StatsPoint> points) {
    return PortfolioSeriesMath.portfolioStats(latest, allTime, points);
  }

  static PortfolioStats portfolioStats(
      List<RepositoryStatDay> latest, boolean allTime, int tracked, List<StatsPoint> points) {
    return PortfolioSeriesMath.portfolioStats(latest, allTime, tracked, points);
  }

  static boolean contributorsComplete(List<RepositoryStatDay> latest, int tracked) {
    return PortfolioSeriesMath.contributorsComplete(latest, tracked);
  }

  static Integer uniqueContributorCount(List<RepositoryStatDay> rows) {
    return PortfolioSeriesMath.uniqueContributorCount(rows);
  }

  static List<TrafficLeader> topUniqueContributorShares(List<RepositoryStatDay> rows) {
    return PortfolioSeriesMath.topUniqueContributorShares(rows);
  }

  static List<TrafficLeader> topShares(
      List<RepositoryDayTotals> rows, ToLongFunction<RepositoryDayTotals> metric) {
    return PortfolioSeriesMath.topShares(rows, metric);
  }

  static List<TrafficLeader> topStatShares(
      List<RepositoryStatDay> rows, ToIntFunction<RepositoryStatDay> metric) {
    return PortfolioSeriesMath.topStatShares(rows, metric);
  }

  static <T> List<T> dropTrailingGaps(List<T> points, Function<T, Long> views) {
    return PortfolioSeriesMath.dropTrailingGaps(points, views);
  }

  private Map<Long, TrafficNotice> trafficNotices(
      DashboardPeriod period, List<Repository> tracked) {
    return PortfolioTrafficNotices.build(
        period, tracked, LocalDate.now(clock), planningWindow.isOpen(), trafficReads, collections);
  }

  private static CollectionWarning collectionWarning(int partialCount) {
    if (partialCount <= 0) {
      return null;
    }
    String message =
        partialCount == 1
            ? "1 repository has partial collection"
            : partialCount + " repositories have partial collection";
    return new CollectionWarning(partialCount, message);
  }

  static JobStatus jobStatus(CollectionJob job) {
    return new JobStatus(job.jobType().name(), job.status().name(), job.errorMessage());
  }

  private static ActiveCollection activeCollection(List<CollectionRun> latestRuns) {
    CollectionRun active =
        latestRuns.stream()
            .filter(run ->
                run.status() == CollectionRunStatus.RUNNING
                    || run.status() == CollectionRunStatus.PLANNED)
            .findFirst()
            .orElse(null);
    if (active == null) {
      return null;
    }
    return new ActiveCollection(
        active.status().name(), active.successfulJobs(), active.plannedJobs());
  }

  private TrafficCoverage coverage(Set<Long> ids, LocalDate from, LocalDate to) {
    LocalDate end = publishedEnd(to);
    long days = Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(from, end) + 1);
    return new TrafficCoverage(trafficReads.observedDays(ids, from, end), days * ids.size());
  }

  private LocalDate publishedEnd(LocalDate to) {
    return TrafficCompleteness.publishedEnd(to, LocalDate.now(clock).minusDays(1));
  }

  private LocalDate trafficKpiEnd(Set<Long> ids, DashboardPeriod period) {
    LocalDate end = publishedEnd(period.to());
    if (ids.isEmpty()) {
      return end;
    }
    boolean endObserved = trafficReads.observedDays(ids, end, end) >= ids.size();
    return TrafficCompleteness.trafficKpiEnd(period, end, endObserved);
  }

  private LocalDate comparisonFrom(DashboardPeriod period) {
    return TrafficCompleteness.comparisonFrom(period, publishedEnd(period.to()));
  }

  private LocalDate comparisonFrom(DashboardPeriod period, LocalDate end) {
    return TrafficCompleteness.comparisonFrom(period, end);
  }

  static MetricValue metric(
      long current,
      long previous,
      DashboardPeriod period,
      TrafficCoverage coverage,
      TrafficCoverage previousCoverage) {
    return AdminTrafficService.metric(current, previous, period, coverage, previousCoverage);
  }

  private LocalDate fromDate(String period) {
    LocalDate today = LocalDate.now(clock);
    if (period == null || period.isBlank() || "all".equalsIgnoreCase(period)) {
      return null;
    }
    return switch (period.toLowerCase()) {
      case "1d" -> today.minusDays(1);
      case "7d" -> today.minusDays(6);
      case "30d" -> today.minusDays(29);
      case "90d" -> today.minusDays(89);
      case "1y" -> today.minusYears(1).plusDays(1);
      default -> today.minusDays(29);
    };
  }

  public record PortfolioSnapshot(
      int repositories,
      Long views,
      Long visitors,
      Long clones,
      Long uniqueCloners,
      Long stars,
      List<RepositoryMetrics> table) {}

  public record RepositoryMetrics(
      long id, String fullName, Long visitors, Long views, Long clones, Integer stars) {}
}
