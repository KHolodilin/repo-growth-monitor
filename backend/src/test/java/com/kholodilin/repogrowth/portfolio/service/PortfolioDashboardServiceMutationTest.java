package com.kholodilin.repogrowth.portfolio.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.model.CollectionRunStatus;
import com.kholodilin.repogrowth.collection.service.CollectionTrafficProbe;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.ActiveCollection;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.CollectionWarning;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.DashboardState;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.traffic.model.RepositoryPeriodTotals;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PortfolioDashboardServiceMutationTest {

  private static final Instant NOW = Instant.parse("2026-10-19T12:00:00Z");
  private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);
  private static final LocalDate YESTERDAY = TODAY.minusDays(1);

  @Test
  void emptyTrackedRepositoriesUseDedicatedState() {
    PortfolioDashboardService service = serviceBuilder().withTracked(List.of()).build();
    var dashboard = service.dashboard("7d", null, true, Set.of()).response();
    assertThat(dashboard.state()).isEqualTo(DashboardState.NO_REPOSITORIES);
    assertThat(dashboard.summary().repositories()).isZero();
    assertThat(dashboard.collectionWarning()).isNull();
    assertThat(dashboard.activeCollection()).isNull();
  }

  @Test
  void ownerLoginFilterKeepsMatchingNamespaceOnly() {
    Repository kept = repository(13L, "acme/kept");
    Repository other = repository(14L, "orbit/other");
    PortfolioDashboardService service =
        serviceBuilder().withTracked(List.of(kept, other)).withTrafficReady().build();
    var dashboard = service.dashboard("7d", "acme", true, Set.of(kept.ownerId())).response();
    assertThat(dashboard.repositories())
        .extracting(DashboardResponse.RepositoryRow::fullName)
        .containsExactly("acme/kept");
  }

  @Test
  void collectionWarningUsesSingularAndPluralCopy() {
    Repository repo = repository(13L, "acme/one");
    CollectionRun partial =
        new CollectionRun(1L, 13L, TODAY, CollectionRunStatus.PARTIAL, 1, 1, 0, NOW, NOW);
    PortfolioDashboardService first =
        serviceBuilder()
            .withTracked(List.of(repo))
            .withLatestRuns(List.of(partial))
            .withTrafficFirstCollection()
            .build();
    assertThat(
            first
                .dashboard("7d", null, true, Set.of(repo.ownerId()))
                .response()
                .collectionWarning())
        .isEqualTo(new CollectionWarning(1, "1 repository has partial collection"));

    Repository secondRepo = repository(14L, "acme/two");
    CollectionRun secondPartial =
        new CollectionRun(2L, 14L, TODAY, CollectionRunStatus.PARTIAL, 1, 0, 0, NOW, NOW);
    PortfolioDashboardService plural =
        serviceBuilder()
            .withTracked(List.of(repo, secondRepo))
            .withLatestRuns(List.of(partial, secondPartial))
            .withTrafficFirstCollection()
            .build();
    assertThat(
            plural
                .dashboard("7d", null, true, Set.of(repo.ownerId()))
                .response()
                .collectionWarning())
        .isEqualTo(new CollectionWarning(2, "2 repositories have partial collection"));
  }

  @Test
  void activeCollectionSurfacesRunningOrPlannedRuns() {
    Repository repo = repository(13L, "acme/running");
    CollectionRun running =
        new CollectionRun(3L, 13L, TODAY, CollectionRunStatus.RUNNING, 3, 2, 1, NOW, null);
    PortfolioDashboardService runningDashboard =
        serviceBuilder()
            .withTracked(List.of(repo))
            .withLatestRuns(List.of(running))
            .withTrafficFirstCollection()
            .build();
    assertThat(
            runningDashboard
                .dashboard("7d", null, true, Set.of(repo.ownerId()))
                .response()
                .activeCollection())
        .isEqualTo(new ActiveCollection("RUNNING", 2, 3));

    CollectionRun planned =
        new CollectionRun(4L, 13L, TODAY, CollectionRunStatus.PLANNED, 4, 0, 4, NOW, null);
    PortfolioDashboardService plannedDashboard =
        serviceBuilder()
            .withTracked(List.of(repo))
            .withLatestRuns(List.of(planned))
            .withTrafficFirstCollection()
            .build();
    assertThat(
            plannedDashboard
                .dashboard("7d", null, true, Set.of(repo.ownerId()))
                .response()
                .activeCollection())
        .isEqualTo(new ActiveCollection("PLANNED", 0, 4));
  }

  @Test
  void finishedRunsDoNotExposeActiveCollection() {
    Repository repo = repository(13L, "acme/done");
    CollectionRun success =
        new CollectionRun(5L, 13L, TODAY, CollectionRunStatus.SUCCESS, 2, 2, 0, NOW, NOW);
    PortfolioDashboardService service =
        serviceBuilder()
            .withTracked(List.of(repo))
            .withLatestRuns(List.of(success))
            .withTrafficFirstCollection()
            .build();
    assertThat(
            service
                .dashboard("7d", null, true, Set.of(repo.ownerId()))
                .response()
                .activeCollection())
        .isNull();
  }

  @Test
  void firstCollectionSumsStarsOnlyForStatsVisibleRepositories() {
    Repository withStats = repository(13L, "acme/stats");
    Repository withoutStats = repository(14L, "acme/plain");
    PortfolioDashboardService service =
        serviceBuilder()
            .withTracked(List.of(withStats, withoutStats))
            .withLatestRuns(List.of())
            .withTrafficFirstCollection()
            .withPublication((repoId, module) ->
                module != PublicationAccess.Module.STATS || repoId == withStats.id())
            .build();
    var response = service.dashboard("7d", null, false, Set.of(withStats.ownerId())).response();
    assertThat(response.summary().stars().total()).isEqualTo((long) withStats.stars());
    assertThat(response.repositories())
        .filteredOn(row -> row.id() == withoutStats.id())
        .singleElement()
        .satisfies(row -> assertThat(row.stars()).isNull());
  }

  @Test
  void readySubsetAggregatesPerRepositoryTotalsInsteadOfPortfolioShortcut() {
    Repository included = repository(13L, "acme/a");
    Repository excluded = repository(14L, "acme/b");
    PortfolioDashboardService service =
        serviceBuilder()
            .withTracked(List.of(included, excluded))
            .withTrafficReady()
            .withTotalsInRange(
                Map.of(
                    13L, new TrafficTotals(30, 10, 3, 1),
                    14L, new TrafficTotals(5, 2, 0, 0)))
            .build();
    var dashboard =
        service.dashboardForRepositories("7d", List.of(included), Set.of(included.ownerId()));
    assertThat(dashboard.summary().views().value()).isEqualTo(30L);
    assertThat(dashboard.summary().visitors().value()).isEqualTo(10L);
    assertThat(dashboard.stats()).isNotNull();
  }

  @Test
  void publicDashboardHonorsPublicationModuleFilters() {
    Repository hidden = repository(15L, "acme/hidden");
    PortfolioDashboardService service =
        serviceBuilder()
            .withTracked(List.of(hidden))
            .withTrafficReady()
            .withPublication((repoId, module) -> false)
            .build();
    var dashboard = service.dashboard("7d", null, false, Set.of(hidden.ownerId())).response();
    assertThat(dashboard.repositories()).isEmpty();
    assertThat(dashboard.summary().repositories()).isZero();
  }

  @Test
  void readyDashboardBuildsPortfolioStatsFromTrackedDailyStats() {
    Repository repo = repository(13L, "acme/stats");
    RepositoryStatDay row =
        new RepositoryStatDay(repo.id(), repo.fullName(), TODAY.minusDays(1), 10, 4, 2, 1);
    PortfolioDashboardService service =
        serviceBuilder()
            .withTracked(List.of(repo))
            .withTrafficReady()
            .withDailyStats(List.of(row))
            .withLatestStats(List.of(row))
            .build();
    var dashboard = service.dashboard("7d", null, true, Set.of(repo.ownerId())).response();
    assertThat(dashboard.state()).isEqualTo(DashboardState.READY);
    assertThat(dashboard.stats().points()).isNotEmpty();
    assertThat(dashboard.collectionWarning()).isNull();
  }

  private static Repository repository(long id, String fullName) {
    return new Repository(
        id,
        99L,
        1L,
        fullName.substring(fullName.indexOf('/') + 1),
        fullName,
        "desc",
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        21,
        0,
        16,
        1,
        7,
        true,
        NOW,
        NOW,
        NOW,
        NOW,
        null,
        null,
        NOW,
        NOW);
  }

  private static Builder serviceBuilder() {
    return new Builder();
  }

  private static final class Builder {
    private List<Repository> tracked = List.of();
    private List<CollectionRun> latestRuns = List.of();
    private boolean trafficReady;
    private boolean trafficFirstCollection;
    private PublicationAccess publication;
    private Map<Long, TrafficTotals> totalsInRange = Map.of();
    private List<RepositoryStatDay> dailyStats = List.of();
    private List<RepositoryStatDay> latestStats = List.of();

    Builder withTracked(List<Repository> repositories) {
      this.tracked = repositories;
      return this;
    }

    Builder withLatestRuns(List<CollectionRun> runs) {
      this.latestRuns = runs;
      return this;
    }

    Builder withTrafficReady() {
      this.trafficReady = true;
      return this;
    }

    Builder withTrafficFirstCollection() {
      this.trafficFirstCollection = true;
      return this;
    }

    Builder withTotalsInRange(Map<Long, TrafficTotals> totals) {
      this.totalsInRange = totals;
      return this;
    }

    Builder withPublication(PublicationPredicate predicate) {
      this.publication = mock(PublicationAccess.class);
      when(publication.allows(anyLong(), any()))
          .thenAnswer(inv -> predicate.allows(inv.getArgument(0), inv.getArgument(1)));
      return this;
    }

    Builder withDailyStats(List<RepositoryStatDay> rows) {
      this.dailyStats = rows;
      return this;
    }

    Builder withLatestStats(List<RepositoryStatDay> rows) {
      this.latestStats = rows;
      return this;
    }

    PortfolioDashboardService build() {
      RepositoryService repositories = mock(RepositoryService.class);
      TrafficReadService traffic = mock(TrafficReadService.class);
      StatsReadService stats = mock(StatsReadService.class);
      CollectionTrafficProbe collections = mock(CollectionTrafficProbe.class);
      PlanningWindow window = mock(PlanningWindow.class);
      RepositoryHealthService health = mock(RepositoryHealthService.class);
      PortfolioHighlightsService highlights = mock(PortfolioHighlightsService.class);
      PublicationAccess publicationService =
          publication != null ? publication : mock(PublicationAccess.class);
      ActivityClassifier activity = mock(ActivityClassifier.class);

      when(repositories.tracked()).thenReturn(tracked);
      when(repositories.signalsFor(any())).thenReturn(Map.of());
      when(traffic.earliestTrackedTrafficDate()).thenReturn(Optional.of(TODAY.minusDays(6)));
      when(collections.latestPerTrackedRepository()).thenReturn(latestRuns);
      when(collections.findByRunIds(any())).thenReturn(List.of());
      when(collections.latestCompletedAt(any())).thenReturn(null);
      when(health.discoverabilityScore(any())).thenReturn(null);
      when(activity.classify(anyBoolean(), any())).thenReturn(ActivityStatus.ACTIVE);
      when(highlights.build(any(), any(), any(), any()))
          .thenReturn(DashboardResponse.Highlights.none());
      if (publication == null) {
        when(publicationService.allows(anyLong(), any())).thenReturn(true);
      }

      if (trafficReady) {
        when(traffic.hasTrackedTraffic()).thenReturn(true);
        when(traffic.totalsByRepository(any(), any(), any()))
            .thenAnswer(invocation -> {
              Set<Long> ids = invocation.getArgument(0);
              Map<Long, TrafficTotals> byRepository = new HashMap<>();
              for (Long id : ids) {
                byRepository.put(id, totalsInRange.getOrDefault(id, new TrafficTotals(8, 4, 1, 1)));
              }
              return byRepository;
            });
        when(traffic.portfolioTotalsInRange(any(), any()))
            .thenReturn(new TrafficTotals(1, 1, 1, 1));
        when(traffic.dailyByRepository(any(), any())).thenReturn(List.of());
        when(traffic.trackedTrafficDays(any(), any())).thenReturn(List.of());
        when(traffic.observedDays(any(), any(), any()))
            .thenReturn((long) Math.max(1, tracked.size()));
        when(traffic.observedDaysByRepository(any(), any(), any()))
            .thenAnswer(invocation -> {
              Set<Long> ids = invocation.getArgument(0);
              Map<Long, Long> observed = new HashMap<>();
              ids.forEach(id -> observed.put(id, (long) Math.max(1, tracked.size())));
              return observed;
            });
        when(traffic.totalsByTrackedRepository(any(), any()))
            .thenReturn(
                tracked.stream()
                    .map(repo ->
                        new RepositoryPeriodTotals(
                            repo.id(),
                            repo.fullName(),
                            4,
                            8,
                            1,
                            repo.stars(),
                            repo.forks(),
                            false,
                            NOW,
                            NOW))
                    .toList());
        when(stats.starsChangeSince(any(), any())).thenReturn(0L);
        when(stats.trackedDailyStats(any(), any())).thenReturn(dailyStats);
        when(stats.latestTrackedDailyStatsOnOrBefore(any())).thenReturn(latestStats);
        when(window.isOpen()).thenReturn(true);
      } else if (trafficFirstCollection) {
        when(traffic.hasTrackedTraffic()).thenReturn(false);
        when(traffic.latestSavedTrafficAt(any())).thenReturn(null);
      }

      return new PortfolioDashboardService(
          repositories,
          traffic,
          stats,
          collections,
          activity,
          health,
          highlights,
          window,
          publicationService,
          Clock.fixed(NOW, ZoneOffset.UTC),
          new PortfolioDashboardBatchReads(
              traffic, collections, window, Clock.fixed(NOW, ZoneOffset.UTC)));
    }
  }

  @FunctionalInterface
  private interface PublicationPredicate {
    boolean allows(long repositoryId, PublicationAccess.Module module);
  }
}
