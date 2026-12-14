package com.kholodilin.repogrowth.badges.service.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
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
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyHistoryResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyPoint;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BadgeMetricsSnapshotServiceExtendedTest {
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
    when(filter.filterForMetric(anyList(), any())).thenAnswer(inv -> inv.getArgument(0));
    when(filter.allowsStats(anyLong())).thenReturn(true);
  }

  @Test
  void repositoryMetricsTrafficBlockedAndMissingKpis() {
    Repository repo = repo(10, "demo", 5, false, false);
    when(repositories.list(false)).thenReturn(List.of(repo));
    when(repositories.get(10L)).thenReturn(repo);
    when(filter.allowsDashboard(10L)).thenReturn(true);
    when(filter.allowsTraffic(10L)).thenReturn(false);
    when(filter.filterDashboard(anyList())).thenReturn(List.of(repo));
    when(filter.ids(anyList())).thenReturn(List.of(10L));

    KpiValue missing =
        new KpiValue(
            null, Unit.COUNT, DataStatus.MISSING, null, new Coverage(0, 30, "days"), Instant.EPOCH);
    KpiValue stars =
        new KpiValue(
            BigDecimal.TEN,
            Unit.COUNT,
            DataStatus.COMPLETE,
            new KpiChange(null, null),
            new Coverage(30, 30, "days"),
            Instant.EPOCH);
    when(stats.repositoryKpi(eq(10L), eq("30d")))
        .thenReturn(
            new StatsKpiResponse(
                KpiScope.REPOSITORY,
                "10",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 12), LocalDate.of(2024, 2, 10)),
                null,
                new StatsKpiResponse.Metrics(stars, missing, stars, stars)));
    when(stats.repositoryHistoryResponse(eq(10L), eq("30d")))
        .thenReturn(
            new StatsHistoryResponse(
                KpiScope.REPOSITORY,
                "10",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 12), LocalDate.of(2024, 2, 10)),
                new StatsTotals(
                    new StatsMetricTotal(10, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null)),
                List.of(new StatsHistoryPoint(LocalDate.of(2024, 2, 1), 10, 1, 1, 1))));

    RepositoryBadgeConfig config =
        new RepositoryBadgeConfig(
            BadgeFormat.STATISTICS_CARD,
            List.of(
                BadgeMetric.STARS,
                BadgeMetric.FORKS,
                BadgeMetric.WATCHERS,
                BadgeMetric.UNIQUE_CONTRIBUTORS,
                BadgeMetric.VIEWS,
                BadgeMetric.VISITORS,
                BadgeMetric.UNIQUE_CLONERS),
            true,
            true,
            true);
    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.REPOSITORY, config, BadgeTheme.LIGHT, Period.D30, 1L, 10L, 0L, true);
    assertThat(snap.metrics().get(BadgeMetric.STARS).value()).isEqualTo(10L);
    assertThat(snap.metrics().get(BadgeMetric.FORKS).missing()).isTrue();
    assertThat(snap.metrics().get(BadgeMetric.VIEWS).missing()).isTrue();
    assertThat(snap.repositoryName()).isEqualTo("demo");

    when(filter.allowsDashboard(10L)).thenReturn(false);
    BadgeMetricsSnapshot blocked =
        service.build(
            BadgeType.REPOSITORY, config, BadgeTheme.LIGHT, Period.D30, 1L, 10L, 0L, true);
    assertThat(blocked.metrics()).isEmpty();
  }

  @Test
  void ownerMetricsWithTrafficSparklinesRepositoriesAndProfileViews() {
    Repository a = repo(1, "alpha", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(filter.ids(List.of(a))).thenReturn(List.of(1L));
    when(filter.filterForMetric(anyList(), any())).thenReturn(List.of(a));

    KpiValue kpi =
        new KpiValue(
            BigDecimal.valueOf(5),
            Unit.COUNT,
            DataStatus.COMPLETE,
            new KpiChange(BigDecimal.ONE, null),
            new Coverage(30, 30, "days"),
            Instant.EPOCH);
    when(stats.ownerKpi(eq(1L), anyList(), eq("7d")))
        .thenReturn(
            new StatsKpiResponse(
                KpiScope.OWNER,
                "1",
                Period.D7,
                new DateRange(LocalDate.of(2024, 2, 4), LocalDate.of(2024, 2, 10)),
                null,
                new StatsKpiResponse.Metrics(kpi, kpi, kpi, kpi)));
    when(traffic.ownerKpi(eq(1L), anyList(), eq("7d")))
        .thenReturn(
            new TrafficKpiResponse(
                KpiScope.OWNER,
                "1",
                Period.D7,
                new DateRange(LocalDate.of(2024, 2, 4), LocalDate.of(2024, 2, 10)),
                null,
                new TrafficKpiResponse.Metrics(kpi, kpi, kpi, kpi)));
    when(stats.ownerHistoryResponse(eq(1L), anyList(), eq("7d")))
        .thenReturn(
            new StatsHistoryResponse(
                KpiScope.OWNER,
                "1",
                Period.D7,
                new DateRange(LocalDate.of(2024, 2, 4), LocalDate.of(2024, 2, 10)),
                new StatsTotals(
                    new StatsMetricTotal(5, 1, null),
                    new StatsMetricTotal(5, 1, null),
                    new StatsMetricTotal(5, 1, null),
                    new StatsMetricTotal(5, 1, null)),
                List.of(new StatsHistoryPoint(LocalDate.of(2024, 2, 5), 5, 5, 5, 5))));
    when(traffic.ownerDailyHistory(eq(1L), anyList(), eq("7d")))
        .thenReturn(
            new DailyHistoryResponse(
                KpiScope.OWNER,
                "1",
                Period.D7,
                new DateRange(LocalDate.of(2024, 2, 4), LocalDate.of(2024, 2, 10)),
                List.of(new DailyPoint(LocalDate.of(2024, 2, 5), 9L, 3L, 1L, 2L)),
                null,
                null));

    ProfileBadgeConfig config =
        new ProfileBadgeConfig(
            BadgeFormat.STATISTICS_CARD,
            List.of(
                BadgeMetric.STARS,
                BadgeMetric.FORKS,
                BadgeMetric.WATCHERS,
                BadgeMetric.UNIQUE_CONTRIBUTORS,
                BadgeMetric.VIEWS,
                BadgeMetric.VISITORS,
                BadgeMetric.UNIQUE_CLONERS,
                BadgeMetric.REPOSITORIES),
            true,
            true,
            true,
            true);
    BadgeMetricsSnapshot snap =
        service.build(BadgeType.PROFILE, config, BadgeTheme.DARK, Period.D7, 1L, null, 42L, true);
    assertThat(snap.metrics().get(BadgeMetric.REPOSITORIES).value()).isEqualTo(1L);
    assertThat(snap.metrics().get(BadgeMetric.PROFILE_VIEWS).value()).isEqualTo(42L);
    assertThat(snap.sparklines().get(BadgeMetric.VIEWS)).isNotEmpty();
    assertThat(snap.sparklines().get(BadgeMetric.VISITORS)).isNotEmpty();
    assertThat(snap.sparklines().get(BadgeMetric.UNIQUE_CLONERS)).isNotEmpty();
  }

  @Test
  void portfolioGainedPerDaySkipsIncompleteDaysAndEmptyScope() {
    when(repositories.list(false)).thenReturn(List.of());
    when(filter.filterDashboard(anyList())).thenReturn(List.of());
    when(filter.ids(List.of())).thenReturn(List.of());
    BadgeMetricsSnapshot empty =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true),
            BadgeTheme.LIGHT,
            Period.ALL,
            1L,
            null,
            0L,
            true);
    assertThat(empty.portfolioPoints()).isEmpty();
    assertThat(empty.portfolioTotal()).isNull();

    Repository a = repo(1, "alpha", 10, false, false);
    Repository b = repo(2, "beta", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a, b));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a, b));
    when(filter.ids(List.of(a, b))).thenReturn(List.of(1L, 2L));
    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 1), 5, 0, 0, 0),
                // incomplete day — beta missing → omitted (missing ≠ zero)
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 2), 6, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 2, 2), 6, 0, 0, 0),
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 3), 8, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 2, 3), 7, 0, 0, 0),
                new RepositoryStatDay(99L, "other", LocalDate.of(2024, 2, 3), 100, 0, 0, 0)));
    BadgeMetricsSnapshot gained =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(gained.portfolioPoints()).hasSize(1);
    assertThat(gained.portfolioPoints().getFirst().value()).isEqualTo(3L);
    assertThat(gained.portfolioGained()).isEqualTo(3L);
  }

  @Test
  void topRepositoriesManualStarsGainedTrafficAndExclusions() {
    Repository a = repo(1, "alpha", 20, false, false);
    Repository b = repo(2, "beta", 15, false, false);
    Repository archived = repo(3, "old", 99, true, false);
    Repository fork = repo(4, "fork", 50, false, true);
    when(repositories.list(false)).thenReturn(List.of(a, b, archived, fork));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a, b, archived, fork));
    when(filter.filterForMetric(anyList(), any())).thenAnswer(inv -> inv.getArgument(0));
    when(filter.ids(anyList()))
        .thenAnswer(inv ->
            ((List<?>) inv.getArgument(0)).stream().map(r -> ((Repository) r).id()).toList());

    when(stats.latestTrackedDailyStatsOnOrBefore(any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 1, 11), 10, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 1, 11), 14, 0, 0, 0)));
    when(traffic.totalsInRange(eq(1L), any(), any())).thenReturn(new TrafficTotals(100, 10, 1, 5));
    when(traffic.totalsInRange(eq(2L), any(), any())).thenReturn(new TrafficTotals(40, 4, 1, 2));
    when(stats.repositoryHistoryResponse(anyLong(), anyString()))
        .thenReturn(
            new StatsHistoryResponse(
                KpiScope.REPOSITORY,
                "1",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 12), LocalDate.of(2024, 2, 10)),
                new StatsTotals(
                    new StatsMetricTotal(20, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null)),
                List.of(new StatsHistoryPoint(LocalDate.of(2024, 2, 1), 20, 0, 0, 0))));

    BadgeMetricsSnapshot gained =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                6,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.STARS_GAINED,
                List.of(),
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(gained.topRepositories()).extracting(i -> i.name()).containsExactly("alpha", "beta");
    assertThat(gained.topRepositories().getFirst().selectedMetricValue()).isEqualTo(10L);

    BadgeMetricsSnapshot visitors =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                6,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.VISITORS,
                List.of(),
                true,
                true,
                false,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(visitors.topRepositories().getFirst().name()).isEqualTo("alpha");

    BadgeMetricsSnapshot cloners =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                6,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.UNIQUE_CLONERS,
                List.of(),
                true,
                true,
                false,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(cloners.topRepositories().getFirst().selectedMetricValue()).isEqualTo(5L);

    BadgeMetricsSnapshot manual =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                4,
                TopRepositoriesConfig.SelectionMode.MANUAL,
                BadgeMetric.STARS,
                List.of(2L, 1L, 99L),
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            false);
    assertThat(manual.topRepositories()).extracting(i -> i.name()).containsExactly("beta", "alpha");

    BadgeMetricsSnapshot views =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                6,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.VIEWS,
                List.of(),
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(views.topRepositories().getFirst().selectedMetricValue()).isEqualTo(100L);
  }

  @Test
  void topRepositoriesRanksByForksWatchersContributorsAndClones() {
    Repository a =
        new Repository(
            1L,
            1L,
            1L,
            "alpha",
            "owner/alpha",
            "desc",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            10,
            8,
            30,
            0,
            4,
            true,
            Instant.EPOCH,
            Instant.EPOCH,
            Instant.EPOCH,
            Instant.EPOCH,
            null,
            null,
            Instant.EPOCH,
            Instant.EPOCH);
    Repository b =
        new Repository(
            2L,
            2L,
            1L,
            "beta",
            "owner/beta",
            "desc",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            20,
            null,
            5,
            0,
            9,
            true,
            Instant.EPOCH,
            Instant.EPOCH,
            Instant.EPOCH,
            Instant.EPOCH,
            null,
            null,
            Instant.EPOCH,
            Instant.EPOCH);
    when(repositories.list(false)).thenReturn(List.of(a, b));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a, b));
    when(filter.filterForMetric(anyList(), any())).thenAnswer(inv -> inv.getArgument(0));
    when(filter.ids(anyList()))
        .thenAnswer(inv ->
            ((List<?>) inv.getArgument(0)).stream().map(r -> ((Repository) r).id()).toList());
    when(traffic.totalsInRange(eq(1L), any(), any())).thenReturn(new TrafficTotals(1, 1, 50, 1));
    when(traffic.totalsInRange(eq(2L), any(), any())).thenReturn(new TrafficTotals(1, 1, 10, 1));

    BadgeMetricsSnapshot forks =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                3,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.FORKS,
                List.of(),
                false,
                false,
                false,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(forks.topRepositories()).extracting(i -> i.name()).containsExactly("alpha", "beta");

    BadgeMetricsSnapshot watchers =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                3,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.WATCHERS,
                List.of(),
                false,
                false,
                false,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(watchers.topRepositories()).extracting(i -> i.name()).containsExactly("alpha");

    BadgeMetricsSnapshot contributors =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                3,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.UNIQUE_CONTRIBUTORS,
                List.of(),
                false,
                false,
                false,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(contributors.topRepositories())
        .extracting(i -> i.name())
        .containsExactly("beta", "alpha");

    BadgeMetricsSnapshot clones =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                3,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.CLONES,
                List.of(),
                false,
                false,
                false,
                true,
                true,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(clones.topRepositories().getFirst().selectedMetricValue()).isEqualTo(50L);
  }

  @Test
  void privateRepositoryPathWithoutPublicFilterAndNullKpi() {
    Repository repo = repo(10, "demo", 5, false, false);
    when(repositories.list(false)).thenReturn(List.of(repo));
    when(repositories.get(10L)).thenReturn(repo);
    when(stats.repositoryKpi(eq(10L), eq("90d"))).thenReturn(null);
    when(traffic.repositoryKpi(eq(10L), eq("90d"))).thenReturn(null);
    RepositoryBadgeConfig config =
        new RepositoryBadgeConfig(
            BadgeFormat.COMPACT, List.of(BadgeMetric.STARS, BadgeMetric.VIEWS), false, false, true);
    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.REPOSITORY, config, BadgeTheme.LIGHT, Period.D90, 1L, 10L, 0L, false);
    assertThat(snap.metrics().get(BadgeMetric.STARS).missing()).isTrue();
    assertThat(snap.metrics().get(BadgeMetric.VIEWS).missing()).isTrue();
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
