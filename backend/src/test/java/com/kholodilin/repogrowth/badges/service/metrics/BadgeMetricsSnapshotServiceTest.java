package com.kholodilin.repogrowth.badges.service.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.model.kpi.Coverage;
import com.kholodilin.repogrowth.common.model.kpi.DataStatus;
import com.kholodilin.repogrowth.common.model.kpi.KpiChange;
import com.kholodilin.repogrowth.common.model.kpi.KpiScope;
import com.kholodilin.repogrowth.common.model.kpi.KpiValue;
import com.kholodilin.repogrowth.common.model.kpi.Unit;
import com.kholodilin.repogrowth.common.model.period.DateRange;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.model.StatsKpiResponse;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryPoint;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryResponse;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsMetricTotal;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsTotals;
import com.kholodilin.repogrowth.traffic.model.TrafficKpiResponse;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BadgeMetricsSnapshotServiceTest {
  RepositoryService repositories;
  StatsReadService stats;
  TrafficReadService traffic;
  BadgePublicFilter filter;
  BadgeMetricsSnapshotService service;
  Clock clock = Clock.fixed(Instant.parse("2024-02-10T12:00:00Z"), ZoneOffset.UTC);

  @BeforeEach
  void setUp() {
    repositories = mock(RepositoryService.class);
    stats = mock(StatsReadService.class);
    traffic = mock(TrafficReadService.class);
    filter = mock(BadgePublicFilter.class);
    service =
        new BadgeMetricsSnapshotService(
            repositories,
            filter,
            new BadgeOwnerMetricsFiller(new BadgeOwnerMetricsSources(stats, traffic, filter)),
            new BadgeRepositoryMetricsFiller(stats, traffic, filter),
            new PortfolioSeriesBuilder(stats, traffic, filter, clock),
            new TopRepositoriesAssembler(stats, traffic, filter, clock),
            org.mockito.Mockito.mock(MostUsedLanguagesAssembler.class));
    when(repositories.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "owner", OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH));
  }

  @Test
  void publicProjectionFiltersBeforeAggregateAndRanksWithTieBreak() {
    Repository a = repo(1, "alpha", 10, false, false);
    Repository b = repo(2, "beta", 10, false, false);
    Repository archived = repo(3, "old", 99, true, false);
    when(repositories.list(false)).thenReturn(List.of(a, b, archived));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a, b));
    when(filter.ids(List.of(a, b))).thenReturn(List.of(1L, 2L));
    when(filter.filterForMetric(anyList(), any())).thenReturn(List.of(a, b));

    KpiValue stars =
        new KpiValue(
            BigDecimal.valueOf(20),
            Unit.COUNT,
            DataStatus.COMPLETE,
            new KpiChange(BigDecimal.ONE, null),
            new Coverage(30, 30, "days"),
            Instant.EPOCH);
    when(stats.ownerKpi(eq(1L), anyList(), eq("30d")))
        .thenReturn(
            new StatsKpiResponse(
                KpiScope.OWNER,
                "1",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 12), LocalDate.of(2024, 2, 10)),
                null,
                new StatsKpiResponse.Metrics(stars, stars, stars, stars)));
    when(traffic.ownerKpi(eq(1L), anyList(), eq("30d")))
        .thenReturn(
            new TrafficKpiResponse(
                KpiScope.OWNER,
                "1",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 12), LocalDate.of(2024, 2, 10)),
                null,
                new TrafficKpiResponse.Metrics(stars, stars, stars, stars)));
    when(stats.ownerHistoryResponse(eq(1L), anyList(), eq("30d")))
        .thenReturn(
            new StatsHistoryResponse(
                KpiScope.OWNER,
                "1",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 12), LocalDate.of(2024, 2, 10)),
                new StatsTotals(
                    new StatsMetricTotal(20, 1, null),
                    new StatsMetricTotal(20, 1, null),
                    new StatsMetricTotal(20, 1, null),
                    new StatsMetricTotal(20, 1, null)),
                List.of(new StatsHistoryPoint(LocalDate.of(2024, 2, 1), 18, 1, 1, 1))));

    ProfileBadgeConfig profile = ProfileBadgeConfig.defaults();
    BadgeMetricsSnapshot snap =
        service.build(BadgeType.PROFILE, profile, BadgeTheme.LIGHT, Period.D30, 1L, null, 0L, true);
    assertThat(snap.metrics().get(BadgeMetric.STARS).value()).isEqualTo(20L);
    assertThat(snap.sparklines().get(BadgeMetric.STARS)).isNotEmpty();

    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 1), 5, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 2, 1), 5, 0, 0, 0),
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 2), 6, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 2, 2), 6, 0, 0, 0)));
    BadgeMetricsSnapshot portfolio =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            PortfolioGrowthConfig.defaults(),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(portfolio.portfolioPoints()).isNotEmpty();

    when(traffic.totalsInRange(eq(1L), any(), any())).thenReturn(new TrafficTotals(100, 10, 1, 1));
    when(traffic.totalsInRange(eq(2L), any(), any())).thenReturn(new TrafficTotals(50, 5, 1, 1));
    when(stats.repositoryHistoryResponse(anyLong(), anyString()))
        .thenReturn(
            new StatsHistoryResponse(
                KpiScope.REPOSITORY,
                "1",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 12), LocalDate.of(2024, 2, 10)),
                new StatsTotals(
                    new StatsMetricTotal(10, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null)),
                List.of(new StatsHistoryPoint(LocalDate.of(2024, 2, 1), 10, 0, 0, 0))));

    TopRepositoriesConfig top =
        new TopRepositoriesConfig(
            6,
            TopRepositoriesConfig.SelectionMode.AUTOMATIC,
            BadgeMetric.STARS,
            List.of(),
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            true);
    BadgeMetricsSnapshot ranked =
        service.build(
            BadgeType.TOP_REPOSITORIES, top, BadgeTheme.LIGHT, Period.D30, 1L, null, 0L, true);
    // equal stars → alphabetical tie-break: alpha before beta
    assertThat(ranked.topRepositories()).extracting(i -> i.name()).containsExactly("alpha", "beta");

    BadgeMetricsSnapshot views =
        service.build(
            BadgeType.VIEW_COUNTER,
            ViewCounterConfig.defaults(),
            BadgeTheme.DARK,
            Period.D30,
            1L,
            null,
            42L,
            false);
    assertThat(views.profileViews()).isEqualTo(42L);
  }

  private static Repository repo(long id, String name, int stars, boolean archived, boolean fork) {
    return new Repository(
        id,
        id,
        1L,
        name,
        "owner/" + name,
        "desc",
        "PUBLIC",
        "main",
        "Java",
        fork,
        archived,
        stars,
        1,
        1,
        0,
        0,
        true,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        null,
        null,
        Instant.EPOCH,
        Instant.EPOCH);
  }
}
