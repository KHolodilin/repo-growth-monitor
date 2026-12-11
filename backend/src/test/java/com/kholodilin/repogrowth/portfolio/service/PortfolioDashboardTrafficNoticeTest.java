package com.kholodilin.repogrowth.portfolio.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionJobStatus;
import com.kholodilin.repogrowth.collection.model.CollectionJobType;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.model.CollectionRunStatus;
import com.kholodilin.repogrowth.collection.service.CollectionTrafficProbe;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.Highlights;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.traffic.model.LatestTrafficDate;
import com.kholodilin.repogrowth.traffic.model.PathSnapshot;
import com.kholodilin.repogrowth.traffic.model.ReferrerSnapshot;
import com.kholodilin.repogrowth.traffic.model.RepositoryPeriodTotals;
import com.kholodilin.repogrowth.traffic.model.StoredTrafficDay;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJobStatus;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionRun;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.repository.TrafficJdbcRepository;
import com.kholodilin.repogrowth.traffic.service.AdminTrafficService;
import com.kholodilin.repogrowth.traffic.service.TrafficCollectionProbe;
import com.kholodilin.repogrowth.traffic.service.TrafficCollectionRunMapper;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PortfolioDashboardTrafficNoticeTest {

  private static final Instant NOW = Instant.parse("2026-10-19T12:00:00Z");
  private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);
  private static final LocalDate YESTERDAY = TODAY.minusDays(1);

  @Test
  void repositoryPageNamesAFailedJobAndAMissedRun() {
    Repository repository = repository(13L, "acme/outbox");
    RepositoryService repositories = mock(RepositoryService.class);
    TrafficJdbcRepository traffic = mock(TrafficJdbcRepository.class);
    TrafficCollectionProbe collections = mock(TrafficCollectionProbe.class);
    PlanningWindow window = mock(PlanningWindow.class);
    when(repositories.get(13L)).thenReturn(repository);
    when(repositories.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 9L, "acme", OwnerType.USER, null, "https://github.com/acme", NOW, NOW));
    when(traffic.history(anyLong(), any())).thenReturn(List.of());
    when(traffic.totalsInRange(anyLong(), any(), any())).thenReturn(new TrafficTotals(0, 0, 0, 0));
    when(collections.latestForRepository(13L)).thenReturn(Optional.empty());
    when(traffic.latestReferrerSnapshot(13L)).thenReturn(new ReferrerSnapshot(null, List.of()));
    when(traffic.latestPathSnapshot(anyLong(), anyBoolean()))
        .thenReturn(new PathSnapshot(null, List.of()));
    TrafficCollectionRun run =
        new TrafficCollectionRun(5L, 13L, TODAY, "PARTIAL", 2, 1, 1, NOW, NOW);
    when(collections.find(13L, TODAY)).thenReturn(Optional.of(run));
    when(collections.findByRun(5L))
        .thenReturn(
            List.of(
                trafficJob(2L, "REFERRERS", TrafficCollectionJobStatus.SUCCESS, null, null),
                trafficJob(
                    1L,
                    TrafficCollectionJob.TRAFFIC,
                    TrafficCollectionJobStatus.FAILED,
                    "GITHUB_API_ERROR",
                    "boom")));
    when(traffic.latestDate(13L)).thenReturn(Optional.of(TODAY.minusDays(3)));
    when(window.isOpen()).thenReturn(true);
    AdminTrafficService service =
        new AdminTrafficService(
            repositories,
            traffic,
            collections,
            mock(TrafficCollectionRunMapper.class),
            window,
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThat(service.traffic(13L, "7d", false).trafficGap().reason())
        .isEqualTo("COLLECTION_FAILED");

    when(collections.find(13L, TODAY)).thenReturn(Optional.empty());
    when(traffic.latestDate(13L)).thenReturn(Optional.empty());
    when(window.isOpen()).thenReturn(false);
    assertThat(service.traffic(13L, "7d", false).trafficGap().reason())
        .isEqualTo("COLLECTION_NOT_EXECUTED");

    when(traffic.latestDate(13L)).thenReturn(Optional.of(YESTERDAY));
    when(window.isOpen()).thenReturn(true);
    assertThat(service.traffic(13L, "7d", false).trafficGap()).isNull();
  }

  @Test
  void portfolioSkipsACompleteRepositoryAndANullLatestDate() {
    Repository complete = repository(13L, "acme/complete");
    Repository missing = repository(14L, "acme/missing");
    RepositoryService repositories = mock(RepositoryService.class);
    TrafficReadService traffic = mock(TrafficReadService.class);
    StatsReadService stats = mock(StatsReadService.class);
    CollectionTrafficProbe collections = mock(CollectionTrafficProbe.class);
    PlanningWindow window = mock(PlanningWindow.class);
    RepositoryHealthService health = mock(RepositoryHealthService.class);
    when(repositories.tracked()).thenReturn(List.of(complete, missing));
    when(repositories.signalsFor(any())).thenReturn(Map.of());
    when(traffic.earliestTrackedTrafficDate()).thenReturn(Optional.of(TODAY.minusDays(6)));
    when(traffic.hasTrackedTraffic()).thenReturn(true);
    when(traffic.portfolioTotalsInRange(any(), any())).thenReturn(new TrafficTotals(1, 1, 1, 1));
    when(stats.starsChangeSince(any())).thenReturn(0L);
    when(traffic.dailyByRepository(any(), any())).thenReturn(List.of());
    when(stats.trackedDailyStats(any(), any())).thenReturn(List.of());
    when(stats.latestTrackedDailyStatsOnOrBefore(any())).thenReturn(List.of());
    when(traffic.trackedTrafficDays(any(), any()))
        .thenReturn(
            List.of(
                new StoredTrafficDay(13L, TODAY.minusDays(6)),
                new StoredTrafficDay(13L, TODAY.minusDays(5)),
                new StoredTrafficDay(13L, TODAY.minusDays(4)),
                new StoredTrafficDay(13L, TODAY.minusDays(3)),
                new StoredTrafficDay(13L, TODAY.minusDays(2)),
                new StoredTrafficDay(13L, YESTERDAY),
                new StoredTrafficDay(14L, TODAY.minusDays(2))));
    when(traffic.latestTrackedTrafficDates())
        .thenReturn(
            List.of(
                new LatestTrafficDate(13L, YESTERDAY),
                new LatestTrafficDate(14L, TODAY.minusDays(2)),
                new LatestTrafficDate(15L, null)));
    CollectionRun run =
        new CollectionRun(5L, 13L, TODAY, CollectionRunStatus.SUCCESS, 2, 2, 0, NOW, NOW);
    CollectionRun otherRun =
        new CollectionRun(6L, 14L, TODAY, CollectionRunStatus.SUCCESS, 1, 1, 0, NOW, NOW);
    when(collections.trackedOn(TODAY)).thenReturn(List.of(run, otherRun));
    when(collections.latestPerTrackedRepository()).thenReturn(List.of());
    when(collections.findByRunIds(List.of(5L, 6L)))
        .thenReturn(
            List.of(
                job(2L, 13L, CollectionJobType.REFERRERS, CollectionJobStatus.SUCCESS, null, null),
                job(1L, 13L, CollectionJobType.TRAFFIC, CollectionJobStatus.SUCCESS, null, null),
                job(3L, 14L, CollectionJobType.TRAFFIC, CollectionJobStatus.SUCCESS, null, null)));
    when(health.discoverabilityScore(any())).thenReturn(null);
    when(window.isOpen()).thenReturn(true);
    when(traffic.totalsByTrackedRepository(any(), any()))
        .thenReturn(List.of(totals(13L, "acme/complete"), totals(14L, "acme/missing")));
    PortfolioHighlightsService highlights = mock(PortfolioHighlightsService.class);
    when(highlights.build(any(), any(), any(), any())).thenReturn(Highlights.none());
    ActivityClassifier activity = mock(ActivityClassifier.class);
    when(activity.classify(anyBoolean(), nullable(Instant.class)))
        .thenReturn(ActivityStatus.ACTIVE);
    PortfolioDashboardService service =
        new PortfolioDashboardService(
            repositories,
            traffic,
            stats,
            collections,
            activity,
            health,
            highlights,
            window,
            mock(com.kholodilin.repogrowth.administration.service.PublicationService.class),
            Clock.fixed(NOW, ZoneOffset.UTC),
            new PortfolioDashboardBatchReads(
                traffic, collections, window, Clock.fixed(NOW, ZoneOffset.UTC)));

    var dashboard = service.dashboard("7d", null, true, Set.of(complete.ownerId())).response();

    assertThat(dashboard.repositories())
        .filteredOn(row -> row.id() == 13L)
        .singleElement()
        .satisfies(row -> assertThat(row.trafficNotice()).isNull());
    assertThat(dashboard.repositories())
        .filteredOn(row -> row.id() == 14L)
        .singleElement()
        .satisfies(row -> {
          assertThat(row.trafficNotice().reason()).isEqualTo("GITHUB_DATA_MISSING");
          assertThat(row.trafficNotice().date()).isEqualTo(YESTERDAY);
        });
  }

  private static PortfolioDashboardService service(
      RepositoryService repositories,
      TrafficReadService traffic,
      CollectionTrafficProbe collections,
      PlanningWindow window) {
    return new PortfolioDashboardService(
        repositories,
        traffic,
        mock(StatsReadService.class),
        collections,
        mock(ActivityClassifier.class),
        mock(RepositoryHealthService.class),
        mock(PortfolioHighlightsService.class),
        window,
        mock(com.kholodilin.repogrowth.administration.service.PublicationService.class),
        Clock.fixed(NOW, ZoneOffset.UTC),
        new PortfolioDashboardBatchReads(
            traffic, collections, window, Clock.fixed(NOW, ZoneOffset.UTC)));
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

  private static TrafficCollectionJob trafficJob(
      long id,
      String type,
      TrafficCollectionJobStatus status,
      String errorCode,
      String errorMessage) {
    return new TrafficCollectionJob(
        id, 5L, 13L, type, status, 1, NOW, NOW, errorCode, errorMessage);
  }

  private static CollectionJob job(
      long id,
      long repositoryId,
      CollectionJobType type,
      CollectionJobStatus status,
      String errorCode,
      String errorMessage) {
    return new CollectionJob(
        id,
        5L,
        repositoryId,
        type,
        TODAY,
        status,
        1,
        null,
        null,
        null,
        null,
        NOW,
        errorCode,
        errorMessage);
  }

  private static RepositoryPeriodTotals totals(long id, String fullName) {
    return new RepositoryPeriodTotals(id, fullName, 1, 2, 3, 4, 5, false, NOW, NOW);
  }
}
