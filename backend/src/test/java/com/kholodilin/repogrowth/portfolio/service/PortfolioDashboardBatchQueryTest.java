package com.kholodilin.repogrowth.portfolio.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.service.CollectionTrafficProbe;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.RepositoryRow;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.traffic.model.RepositoryPeriodTotals;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/** Portfolio rows/aggregates stay correct with incomplete data and use bounded batch queries. */
class PortfolioDashboardBatchQueryTest {

  private static final Instant NOW = Instant.parse("2026-10-19T12:00:00Z");
  private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);

  private TrafficReadService traffic;
  private RepositoryService repositories;

  @Test
  void incompleteCoverageHidesMetricsOrGrowthPerRepositoryWithoutPerRepositoryQueries() {
    List<Repository> tracked = List.of(repo(1L), repo(2L), repo(3L), repo(4L));
    // 1 complete; 2 partial current; 3 partial previous; 4 nothing observed.
    PortfolioDashboardService service =
        service(
            tracked,
            (callIndex, ctx) -> {
              Map<Long, Long> observed = new HashMap<>();
              long days = ctx.days();
              boolean current = callIndex == 0;
              observed.put(1L, days);
              observed.put(2L, current ? 3L : days);
              observed.put(3L, current ? days : days - 1);
              return observed;
            });

    DashboardResponse dashboard = service.dashboardForRepositories("7d", tracked, Set.of(1L));

    Map<Long, RepositoryRow> rows = byId(dashboard.repositories());
    assertThat(rows.get(1L).visitors()).isEqualTo(4L);
    assertThat(rows.get(1L).growthPercent()).isNotNull();
    assertThat(rows.get(2L).visitors()).isEqualTo(4L);
    assertThat(rows.get(2L).growthPercent()).isNull();
    assertThat(rows.get(3L).visitors()).isEqualTo(4L);
    assertThat(rows.get(3L).growthPercent()).isNull();
    assertThat(rows.get(4L).visitors()).isNull();
    assertThat(rows.get(4L).views()).isNull();
    assertThat(rows.get(4L).growthPercent()).isNull();
  }

  @Test
  void trafficQueryCountDoesNotGrowWithRepositoryCount() {
    int small = trafficCalls(3);
    int large = trafficCalls(40);

    assertThat(large).isEqualTo(small);
    verify(traffic, never()).totalsInRange(anyLong(), any(), any());
    verify(traffic, never()).totals(anyLong(), any());
  }

  @Test
  void subsetDashboardUsesOneBatchQueryPerWindowForTotalsAndCoverage() {
    List<Repository> tracked = new ArrayList<>();
    for (long id = 1; id <= 12; id++) {
      tracked.add(repo(id));
    }
    PortfolioDashboardService service =
        service(
            tracked,
            (callIndex, ctx) -> {
              Map<Long, Long> observed = new HashMap<>();
              tracked.forEach(repo -> observed.put(repo.id(), ctx.days()));
              return observed;
            });

    DashboardResponse dashboard =
        service.dashboardForRepositories("7d", tracked.subList(0, 10), Set.of(1L));

    assertThat(dashboard.summary().views().value()).isEqualTo(80L);
    verify(traffic, times(2)).observedDaysByRepository(any(), any(), any());
    verify(traffic, times(2)).totalsByRepository(any(), any(), any());
    verify(traffic, never()).totalsInRange(anyLong(), any(), any());
  }

  @Test
  void portfolioSnapshotLoadsTotalsOnceAndTreatsMissingRepositoryAsZero() {
    List<Repository> tracked = List.of(repo(1L), repo(2L));
    PortfolioDashboardService service = service(tracked, (callIndex, ctx) -> Map.of());
    doReturn(tracked).when(repositories).tracked();
    doReturn(Map.of(1L, new TrafficTotals(10, 4, 2, 1)))
        .when(traffic)
        .totalsByRepository(any(), any(), any());

    PortfolioDashboardService.PortfolioSnapshot snapshot = service.portfolio("7d", true);

    verify(traffic, times(1)).totalsByRepository(any(), any(), any());
    verify(traffic, never()).totals(anyLong(), any());
    assertThat(snapshot.views()).isEqualTo(10L);
    assertThat(snapshot.visitors()).isEqualTo(4L);
    assertThat(snapshot.uniqueCloners()).isEqualTo(1L);
    assertThat(snapshot.table())
        .extracting(PortfolioDashboardService.RepositoryMetrics::visitors)
        .containsExactly(4L, 0L);
  }

  private int trafficCalls(int repositoryCount) {
    List<Repository> tracked = new ArrayList<>();
    for (long id = 1; id <= repositoryCount; id++) {
      tracked.add(repo(id));
    }
    PortfolioDashboardService service =
        service(
            tracked,
            (callIndex, ctx) -> {
              Map<Long, Long> observed = new HashMap<>();
              tracked.forEach(repo -> observed.put(repo.id(), ctx.days()));
              return observed;
            });
    org.mockito.Mockito.clearInvocations(traffic);
    service.dashboardForRepositories("7d", tracked.subList(0, tracked.size()), Set.of(1L));
    return org.mockito.Mockito.mockingDetails(traffic).getInvocations().size();
  }

  private record CoverageContext(long days) {}

  private PortfolioDashboardService service(
      List<Repository> tracked, BiFunction<Integer, CoverageContext, Map<Long, Long>> observed) {
    traffic = mock(TrafficReadService.class);
    repositories = mock(RepositoryService.class);
    StatsReadService stats = mock(StatsReadService.class);
    CollectionTrafficProbe collections = mock(CollectionTrafficProbe.class);
    PlanningWindow window = mock(PlanningWindow.class);
    RepositoryHealthService health = mock(RepositoryHealthService.class);
    PortfolioHighlightsService highlights = mock(PortfolioHighlightsService.class);
    PublicationAccess publication = mock(PublicationAccess.class);
    ActivityClassifier activity = mock(ActivityClassifier.class);

    List<Repository> installTracked = new ArrayList<>(tracked);
    installTracked.add(repo(9_999L));
    when(repositories.tracked()).thenReturn(installTracked);
    when(repositories.signalsFor(any())).thenReturn(Map.of());
    when(traffic.earliestTrackedTrafficDate()).thenReturn(Optional.of(TODAY.minusDays(30)));
    when(traffic.hasTrackedTraffic()).thenReturn(true);
    when(traffic.observedDays(any(), any(), any())).thenReturn(1L);
    when(traffic.dailyByRepository(any(), any())).thenReturn(List.of());
    when(traffic.trackedTrafficDays(any(), any())).thenReturn(List.of());
    when(traffic.latestTrackedTrafficDates()).thenReturn(List.of());
    when(traffic.totalsByTrackedRepository(any(), any()))
        .thenReturn(
            tracked.stream()
                .map(repo ->
                    new RepositoryPeriodTotals(
                        repo.id(), repo.fullName(), 4, 8, 1, 21, 0, false, NOW, NOW))
                .toList());
    when(traffic.totalsByRepository(any(), any(), any()))
        .thenAnswer(invocation -> {
          Set<Long> ids = invocation.getArgument(0);
          Map<Long, TrafficTotals> totals = new HashMap<>();
          ids.forEach(id -> totals.put(id, new TrafficTotals(8, 4, 1, 1)));
          return totals;
        });
    AtomicInteger calls = new AtomicInteger();
    when(traffic.observedDaysByRepository(any(), any(), any()))
        .thenAnswer(invocation -> {
          LocalDate from = invocation.getArgument(1);
          LocalDate to = invocation.getArgument(2);
          return observed.apply(
              calls.getAndIncrement(), new CoverageContext(ChronoUnit.DAYS.between(from, to) + 1));
        });
    when(stats.starsChangeSince(any(), any())).thenReturn(0L);
    when(stats.trackedDailyStats(any(), any())).thenReturn(List.of());
    when(stats.latestTrackedDailyStatsOnOrBefore(any())).thenReturn(List.of());
    when(collections.latestPerTrackedRepository()).thenReturn(List.of());
    when(collections.findByRunIds(any())).thenReturn(List.of());
    when(collections.trackedOn(any())).thenReturn(List.of());
    when(highlights.build(any(), any(), any(), any()))
        .thenReturn(DashboardResponse.Highlights.none());
    when(activity.classify(anyBoolean(), any())).thenReturn(ActivityStatus.ACTIVE);
    when(publication.allows(anyLong(), any())).thenReturn(true);
    when(window.isOpen()).thenReturn(true);
    return new PortfolioDashboardService(
        repositories,
        traffic,
        stats,
        collections,
        activity,
        health,
        highlights,
        window,
        publication,
        Clock.fixed(NOW, ZoneOffset.UTC),
        new PortfolioDashboardBatchReads(
            traffic, collections, window, Clock.fixed(NOW, ZoneOffset.UTC)));
  }

  private static Map<Long, RepositoryRow> byId(List<RepositoryRow> rows) {
    Map<Long, RepositoryRow> byId = new HashMap<>();
    rows.forEach(row -> byId.put(row.id(), row));
    return byId;
  }

  private static Repository repo(long id) {
    return new Repository(
        id,
        99L,
        1L,
        "repo-" + id,
        "acme/repo-" + id,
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
}
