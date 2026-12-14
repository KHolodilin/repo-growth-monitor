package com.kholodilin.repogrowth.badges.service.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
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
import com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BadgeMetricsSnapshotServiceMutationTest {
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
  void publicationFilterRunsBeforeTrafficRanking() {
    Repository a = repo(1, "alpha", 20, false, false);
    Repository b = repo(2, "beta", 15, false, false);
    when(repositories.list(false)).thenReturn(List.of(a, b));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a, b));
    // Only beta is traffic-published — ranking must not include alpha.
    when(filter.filterForMetric(anyList(), eq(BadgeMetric.VIEWS))).thenReturn(List.of(b));
    when(traffic.totalsInRange(eq(2L), any(), any())).thenReturn(new TrafficTotals(40, 4, 1, 2));
    when(traffic.totalsInRange(eq(1L), any(), any())).thenReturn(new TrafficTotals(999, 9, 1, 9));

    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                6,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.VIEWS,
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

    assertThat(snap.topRepositories()).extracting(i -> i.name()).containsExactly("beta");
    assertThat(snap.topRepositories().getFirst().selectedMetricValue()).isEqualTo(40L);
    verify(filter).filterForMetric(anyList(), eq(BadgeMetric.VIEWS));
    verify(traffic, never()).totalsInRange(eq(1L), any(), any());
  }

  @Test
  void starsRankingUsesNameThenIdTieBreakAndCountLimit() {
    Repository a = repo(10, "zeta", 50, false, false);
    Repository b = repo(2, "alpha", 50, false, false);
    Repository c = repo(3, "Alpha", 50, false, false);
    Repository d = repo(4, "low", 1, false, false);
    when(repositories.list(false)).thenReturn(List.of(a, b, c, d));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a, b, c, d));

    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                2,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.STARS,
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
            false);

    // Equal stars → case-insensitive name, then id.
    assertThat(snap.topRepositories()).extracting(i -> i.name()).containsExactly("alpha", "Alpha");
    assertThat(snap.topRepositories()).hasSize(2);
  }

  @Test
  void starsGainedSkipsReposWithoutBaselineAndNegativeDays() {
    Repository a = repo(1, "alpha", 12, false, false);
    Repository b = repo(2, "beta", 20, false, false);
    when(repositories.list(false)).thenReturn(List.of(a, b));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a, b));
    when(filter.filterForMetric(anyList(), eq(BadgeMetric.STARS_GAINED))).thenReturn(List.of(a, b));
    when(stats.latestTrackedDailyStatsOnOrBefore(any()))
        .thenReturn(
            List.of(new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 1, 11), 10, 0, 0, 0)));
    // beta has no baseline → excluded from rankValues

    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                6,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.STARS_GAINED,
                List.of(),
                false,
                false,
                false,
                false,
                false,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            false);
    assertThat(snap.topRepositories()).extracting(i -> i.name()).containsExactly("alpha");
    assertThat(snap.topRepositories().getFirst().selectedMetricValue()).isEqualTo(2L);
  }

  @Test
  void portfolioAllUsesEarliestHistoryNotOnlyToday() {
    Repository a = repo(1, "alpha", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(filter.ids(List.of(a))).thenReturn(List.of(1L));
    when(stats.earliestDailyStatsDate(1L)).thenReturn(Optional.of(LocalDate.of(2024, 1, 1)));
    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 1, 1), 5, 0, 0, 0),
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 1, 15), 8, 0, 0, 0),
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 10), 12, 0, 0, 0)));

    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.TOTAL_STARS, true),
            BadgeTheme.LIGHT,
            Period.ALL,
            1L,
            null,
            0L,
            true);

    ArgumentCaptor<LocalDate> fromCap = ArgumentCaptor.forClass(LocalDate.class);
    ArgumentCaptor<LocalDate> toCap = ArgumentCaptor.forClass(LocalDate.class);
    verify(stats).trackedDailyStats(fromCap.capture(), toCap.capture());
    assertThat(fromCap.getValue()).isEqualTo(LocalDate.of(2024, 1, 1));
    assertThat(toCap.getValue()).isEqualTo(LocalDate.of(2024, 2, 10));
    // All time Total uses last-of-month points (Jan last=8, Feb last=12).
    assertThat(snap.portfolioPoints()).extracting(p -> p.value()).containsExactly(8L, 12L);
    assertThat(snap.portfolioGained()).isEqualTo(7L);
    assertThat(snap.portfolioTotal()).isEqualTo(12L);
  }

  @Test
  void portfolioTotalStarsTracksGainedAndOmitsIncompleteDays() {
    Repository a = repo(1, "alpha", 10, false, false);
    Repository b = repo(2, "beta", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a, b));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a, b));
    when(filter.ids(List.of(a, b))).thenReturn(List.of(1L, 2L));
    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 1), 5, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 2, 1), 5, 0, 0, 0),
                // incomplete
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 2), 9, 0, 0, 0),
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 3), 4, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 2, 3), 4, 0, 0, 0)));

    BadgeMetricsSnapshot total =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.TOTAL_STARS, true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(total.portfolioPoints()).extracting(p -> p.value()).containsExactly(10L, 8L);
    assertThat(total.portfolioTotal()).isEqualTo(8L);
    // signed net change includes losses
    assertThat(total.portfolioGained()).isEqualTo(-2L);

    // Rebuild with a positive gain day
    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 1), 5, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 2, 1), 5, 0, 0, 0),
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 3), 8, 0, 0, 0),
                new RepositoryStatDay(2L, "o/b", LocalDate.of(2024, 2, 3), 7, 0, 0, 0)));
    BadgeMetricsSnapshot gained =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.TOTAL_STARS, true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(gained.portfolioPoints()).extracting(p -> p.value()).containsExactly(10L, 15L);
    assertThat(gained.portfolioGained()).isEqualTo(5L);
    assertThat(gained.portfolioTotal()).isEqualTo(15L);
  }

  @Test
  void starsGainedPerDayTotalSumsOnlyPositiveDeltas() {
    Repository a = repo(1, "alpha", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(filter.ids(List.of(a))).thenReturn(List.of(1L));
    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 1), 10, 0, 0, 0),
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 2), 7, 0, 0, 0),
                new RepositoryStatDay(1L, "o/a", LocalDate.of(2024, 2, 3), 12, 0, 0, 0)));

    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(snap.portfolioPoints()).extracting(p -> p.value()).containsExactly(-3L, 5L);
    // total = last known stars; gained = signed net change
    assertThat(snap.portfolioTotal()).isEqualTo(12L);
    assertThat(snap.portfolioGained()).isEqualTo(2L);
  }

  @Test
  void portfolioAllTimeTotalUsesLastOfMonthNotSum() {
    Repository a = repo(1, "alpha", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(filter.ids(List.of(a))).thenReturn(List.of(1L));
    when(stats.earliestDailyStatsDate(1L)).thenReturn(Optional.of(LocalDate.of(2024, 1, 10)));
    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "owner/alpha", LocalDate.of(2024, 1, 10), 10, 0, 0, 0),
                new RepositoryStatDay(1L, "owner/alpha", LocalDate.of(2024, 1, 20), 12, 0, 0, 0),
                new RepositoryStatDay(1L, "owner/alpha", LocalDate.of(2024, 2, 5), 11, 0, 0, 0),
                new RepositoryStatDay(1L, "owner/alpha", LocalDate.of(2024, 2, 28), 15, 0, 0, 0)));

    BadgeMetricsSnapshot total =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.TOTAL_STARS, true),
            BadgeTheme.LIGHT,
            Period.ALL,
            1L,
            null,
            0L,
            true);
    assertThat(total.portfolioPoints())
        .extracting(p -> p.date().getMonthValue() + ":" + p.value())
        .containsExactly("1:12", "2:15");
    assertThat(total.portfolioTotal()).isEqualTo(15L);
    assertThat(total.portfolioGained()).isEqualTo(5L);

    BadgeMetricsSnapshot gains =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true),
            BadgeTheme.LIGHT,
            Period.ALL,
            1L,
            null,
            0L,
            true);
    assertThat(gains.portfolioPoints()).extracting(ChartPoint::value).containsExactly(2L, 3L);
    assertThat(gains.portfolioTotal()).isEqualTo(15L);
    assertThat(gains.portfolioGained()).isEqualTo(5L);
  }

  @Test
  void portfolioForksMetricUsesStatsDayForks() {
    Repository a = repo(1, "alpha", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(filter.ids(List.of(a))).thenReturn(List.of(1L));
    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "owner/alpha", LocalDate.of(2024, 2, 1), 10, 2, 0, 0),
                new RepositoryStatDay(1L, "owner/alpha", LocalDate.of(2024, 2, 2), 10, 5, 0, 0)));

    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.FORKS),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(snap.portfolioPoints()).extracting(p -> p.value()).containsExactly(2L, 5L);
    assertThat(snap.portfolioTotal()).isEqualTo(5L);
    assertThat(snap.portfolioGained()).isEqualTo(3L);
  }

  @Test
  void portfolioViewsMetricAccumulatesTrafficDailyTotals() {
    Repository a = repo(1, "alpha", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(traffic.dailyByRepository(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryDayTotals(LocalDate.of(2024, 2, 1), "owner/alpha", 10, 1, 0, 0),
                new RepositoryDayTotals(LocalDate.of(2024, 2, 2), "owner/alpha", 5, 1, 0, 0)));

    BadgeMetricsSnapshot total =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.VIEWS),
            BadgeTheme.DARK,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(total.portfolioPoints()).extracting(p -> p.value()).containsExactly(10L, 15L);
    assertThat(total.portfolioTotal()).isEqualTo(15L);
    assertThat(total.portfolioGained()).isEqualTo(15L);

    BadgeMetricsSnapshot gained =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true, BadgeMetric.VIEWS),
            BadgeTheme.DARK,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(gained.portfolioPoints()).extracting(p -> p.value()).containsExactly(10L, 5L);
    assertThat(gained.portfolioTotal()).isEqualTo(15L);
    assertThat(gained.portfolioGained()).isEqualTo(15L);
  }

  @Test
  void portfolioTrafficAllTimeUsesEarliestTrackedTrafficDate() {
    Repository a = repo(1, "alpha", 10, false, false);
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(traffic.earliestTrackedTrafficDate()).thenReturn(Optional.of(LocalDate.of(2024, 1, 5)));
    when(traffic.dailyByRepository(any(), any())).thenReturn(List.of());

    service.build(
        BadgeType.PORTFOLIO_GROWTH,
        new PortfolioGrowthConfig(
            PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.VISITORS),
        BadgeTheme.LIGHT,
        Period.ALL,
        1L,
        null,
        0L,
        true);

    ArgumentCaptor<LocalDate> fromCap = ArgumentCaptor.forClass(LocalDate.class);
    verify(traffic).dailyByRepository(fromCap.capture(), any());
    assertThat(fromCap.getValue()).isEqualTo(LocalDate.of(2024, 1, 5));
  }

  @Test
  void portfolioProfileExtrasAndTrafficMetricVariants() {
    Repository a = repo(1, "alpha", 10, false, false);
    Repository blank =
        new Repository(
            2L,
            2L,
            1L,
            "blank",
            "  ",
            "desc",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            1,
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
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(filter.ids(List.of(a))).thenReturn(List.of(1L));
    when(stats.trackedDailyStats(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryStatDay(1L, "owner/alpha", LocalDate.of(2024, 2, 1), 1, 0, 4, 7),
                new RepositoryStatDay(1L, "owner/alpha", LocalDate.of(2024, 2, 2), 1, 0, 6, 9)));

    BadgeMetricsSnapshot watchers =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.WATCHERS),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(watchers.portfolioPoints()).extracting(ChartPoint::value).containsExactly(4L, 6L);

    BadgeMetricsSnapshot contributors =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.UNIQUE_CONTRIBUTORS),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(contributors.portfolioPoints())
        .extracting(ChartPoint::value)
        .containsExactly(7L, 9L);

    BadgeMetricsSnapshot repos =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.REPOSITORIES),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(repos.portfolioPoints()).isEmpty();
    assertThat(repos.portfolioTotal()).isEqualTo(1L);

    BadgeMetricsSnapshot profileViews =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.PROFILE_VIEWS),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(profileViews.portfolioPoints()).isEmpty();
    assertThat(profileViews.portfolioTotal()).isNull();

    when(traffic.dailyByRepository(any(), any()))
        .thenReturn(
            List.of(
                new RepositoryDayTotals(LocalDate.of(2024, 2, 1), "owner/alpha", 1, 2, 3, 4),
                new RepositoryDayTotals(LocalDate.of(2024, 2, 2), "owner/alpha", 1, 2, 5, 6),
                new RepositoryDayTotals(LocalDate.of(2024, 2, 1), "other/x", 9, 9, 9, 9)));
    BadgeMetricsSnapshot clones =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.CLONES),
            BadgeTheme.DARK,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(clones.portfolioPoints()).extracting(ChartPoint::value).containsExactly(3L, 8L);

    BadgeMetricsSnapshot unique =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true, BadgeMetric.UNIQUE_CLONERS),
            BadgeTheme.DARK,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(unique.portfolioPoints()).extracting(ChartPoint::value).containsExactly(4L, 6L);

    when(repositories.list(false)).thenReturn(List.of(blank));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(blank));
    BadgeMetricsSnapshot noNames =
        service.build(
            BadgeType.PORTFOLIO_GROWTH,
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.VIEWS),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            true);
    assertThat(noNames.portfolioPoints()).isEmpty();
  }

  @Test
  void ownerMetricsSkipHistoryWhenMiniChartsOffAndEmptyScope() {
    when(repositories.list(false)).thenReturn(List.of());
    when(filter.filterDashboard(anyList())).thenReturn(List.of());
    when(filter.ids(List.of())).thenReturn(List.of());
    when(filter.filterForMetric(anyList(), any())).thenReturn(List.of());

    ProfileBadgeConfig config =
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT,
            List.of(BadgeMetric.STARS, BadgeMetric.VIEWS, BadgeMetric.REPOSITORIES),
            false,
            false,
            false,
            true);
    BadgeMetricsSnapshot snap =
        service.build(BadgeType.PROFILE, config, BadgeTheme.LIGHT, Period.D7, 1L, null, 0L, true);
    assertThat(snap.metrics().get(BadgeMetric.REPOSITORIES).value()).isEqualTo(0L);
    assertThat(snap.sparklines()).isEmpty();
    verify(stats, never()).ownerHistoryResponse(anyLong(), anyList(), anyString());
    verify(traffic, never()).ownerDailyHistory(anyLong(), anyList(), anyString());
  }

  @Test
  void repositoryNullIdAndChangeExtraction() {
    when(repositories.list(false)).thenReturn(List.of());
    when(filter.filterDashboard(anyList())).thenReturn(List.of());
    BadgeMetricsSnapshot noRepo =
        service.build(
            BadgeType.REPOSITORY,
            new RepositoryBadgeConfig(
                BadgeFormat.COMPACT, List.of(BadgeMetric.STARS), true, true, true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            false);
    assertThat(noRepo.metrics()).isEmpty();
    assertThat(noRepo.repositoryName()).isNull();

    Repository repo = repo(10, "demo", 5, false, false);
    when(repositories.list(false)).thenReturn(List.of(repo));
    when(repositories.get(10L)).thenReturn(repo);
    KpiValue withChange =
        new KpiValue(
            BigDecimal.TEN,
            Unit.COUNT,
            DataStatus.COMPLETE,
            new KpiChange(BigDecimal.valueOf(3), null),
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
                new StatsKpiResponse.Metrics(withChange, withChange, withChange, withChange)));
    when(traffic.repositoryKpi(eq(10L), eq("30d"))).thenReturn(null);
    when(stats.repositoryHistoryResponse(eq(10L), eq("30d")))
        .thenReturn(
            new StatsHistoryResponse(
                KpiScope.REPOSITORY,
                "10",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 12), LocalDate.of(2024, 2, 10)),
                new StatsTotals(
                    new StatsMetricTotal(10, 3, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null)),
                List.of(
                    new StatsHistoryPoint(LocalDate.of(2024, 2, 1), 10, null, 1, null),
                    new StatsHistoryPoint(LocalDate.of(2024, 2, 2), null, 2, null, 3))));

    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.REPOSITORY,
            new RepositoryBadgeConfig(
                BadgeFormat.STATISTICS_CARD,
                List.of(
                    BadgeMetric.STARS,
                    BadgeMetric.FORKS,
                    BadgeMetric.WATCHERS,
                    BadgeMetric.UNIQUE_CONTRIBUTORS),
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            10L,
            0L,
            false);
    assertThat(snap.metrics().get(BadgeMetric.STARS).change()).isEqualTo(3L);
    // null stars on second history point skipped; forks/watchers/contributors nulls skipped
    assertThat(snap.sparklines().get(BadgeMetric.STARS)).hasSize(1);
    assertThat(snap.sparklines().get(BadgeMetric.FORKS)).hasSize(1);
  }

  @Test
  void ownerScopeIgnoresOtherOwnersAndSkipsDashboardFilterWhenPrivate() {
    Repository mine = repo(1, "mine", 10, false, false);
    Repository other =
        new Repository(
            2L,
            2L,
            99L,
            "other",
            "x/other",
            "d",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            99,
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
    when(repositories.list(false)).thenReturn(List.of(mine, other));
    when(filter.filterDashboard(anyList())).thenAnswer(inv -> inv.getArgument(0));
    when(filter.ids(anyList()))
        .thenAnswer(inv ->
            ((List<?>) inv.getArgument(0)).stream().map(r -> ((Repository) r).id()).toList());
    when(filter.filterForMetric(anyList(), any())).thenAnswer(inv -> inv.getArgument(0));
    when(stats.ownerKpi(anyLong(), anyList(), anyString())).thenReturn(null);

    ProfileBadgeConfig config =
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT, List.of(BadgeMetric.REPOSITORIES), false, false, false, true);
    BadgeMetricsSnapshot privateSnap =
        service.build(BadgeType.PROFILE, config, BadgeTheme.LIGHT, Period.D7, 1L, null, 0L, false);
    assertThat(privateSnap.metrics().get(BadgeMetric.REPOSITORIES).value()).isEqualTo(1L);
    verify(filter, never()).filterDashboard(anyList());

    BadgeMetricsSnapshot publicSnap =
        service.build(BadgeType.PROFILE, config, BadgeTheme.LIGHT, Period.D7, 1L, null, 0L, true);
    assertThat(publicSnap.metrics().get(BadgeMetric.REPOSITORIES).value()).isEqualTo(1L);
    verify(filter).filterDashboard(anyList());
  }

  @Test
  void starsOrderUsesRankValuesAndExcludeFlagsHonorFalse() {
    Repository lowNameHighStars = repo(1, "aaa", 100, false, false);
    Repository highNameLowStars = repo(2, "zzz", 1, false, false);
    Repository archived = repo(3, "arch", 50, true, false);
    Repository fork = repo(4, "forked", 40, false, true);
    when(repositories.list(false))
        .thenReturn(List.of(lowNameHighStars, highNameLowStars, archived, fork));
    when(filter.filterDashboard(anyList()))
        .thenReturn(List.of(lowNameHighStars, highNameLowStars, archived, fork));

    BadgeMetricsSnapshot byStars =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                4,
                TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                BadgeMetric.STARS,
                List.of(),
                false,
                false,
                false,
                false,
                false,
                true,
                true,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            null,
            0L,
            false);
    // Rank by stars (not name). If comparing lambda always returns 0, name order wins.
    assertThat(byStars.topRepositories())
        .extracting(i -> i.name())
        .containsExactly("aaa", "arch", "forked", "zzz");
    assertThat(byStars.topRepositories().getFirst().selectedMetricValue()).isEqualTo(100L);
  }

  @Test
  void fromKpiAbsentStatusesAndNullChangeAbsolute() {
    Repository repo = repo(10, "demo", 5, false, false);
    when(repositories.list(false)).thenReturn(List.of(repo));
    when(repositories.get(10L)).thenReturn(repo);
    KpiValue missingStatus =
        new KpiValue(
            BigDecimal.TEN,
            Unit.COUNT,
            DataStatus.MISSING,
            new KpiChange(BigDecimal.ONE, null),
            new Coverage(0, 30, "days"),
            Instant.EPOCH);
    KpiValue nullAbsolute =
        new KpiValue(
            BigDecimal.valueOf(4),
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
                new StatsKpiResponse.Metrics(
                    missingStatus, nullAbsolute, nullAbsolute, nullAbsolute)));
    when(traffic.repositoryKpi(eq(10L), eq("30d"))).thenReturn(null);

    BadgeMetricsSnapshot snap =
        service.build(
            BadgeType.REPOSITORY,
            new RepositoryBadgeConfig(
                BadgeFormat.COMPACT,
                List.of(BadgeMetric.STARS, BadgeMetric.FORKS),
                false,
                false,
                true),
            BadgeTheme.LIGHT,
            Period.D30,
            1L,
            10L,
            0L,
            false);
    assertThat(snap.metrics().get(BadgeMetric.STARS).missing()).isTrue();
    assertThat(snap.metrics().get(BadgeMetric.FORKS).value()).isEqualTo(4L);
    assertThat(snap.metrics().get(BadgeMetric.FORKS).change()).isNull();
  }

  @Test
  void snapshotAndMetricValueNullGuards() {
    BadgeMetricsSnapshot snap =
        new BadgeMetricsSnapshot(
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            "owner",
            null,
            ProfileBadgeConfig.defaults(),
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            0L,
            false);
    assertThat(snap.metrics()).isEmpty();
    assertThat(snap.sparklines()).isEmpty();
    assertThat(snap.portfolioPoints()).isEmpty();
    assertThat(snap.topRepositories()).isEmpty();
    assertThat(BadgeMetricsSnapshot.MetricValue.of(1L, null).change()).isNull();
    assertThat(BadgeMetricsSnapshot.MetricValue.of(1L, 2L).change()).isEqualTo(2L);
  }

  @Test
  void viewCounterAndManualSelectionLanguageNulls() {
    when(repositories.list(false)).thenReturn(List.of());
    when(filter.filterDashboard(anyList())).thenReturn(List.of());
    BadgeMetricsSnapshot views =
        service.build(
            BadgeType.VIEW_COUNTER,
            ViewCounterConfig.defaults(),
            BadgeTheme.DARK,
            Period.D30,
            1L,
            null,
            77L,
            true);
    assertThat(views.metrics().get(BadgeMetric.PROFILE_VIEWS).value()).isEqualTo(77L);
    assertThat(views.profileViews()).isEqualTo(77L);

    Repository a =
        new Repository(
            1L,
            1L,
            1L,
            "alpha",
            "owner/alpha",
            null,
            "PUBLIC",
            "main",
            null,
            false,
            false,
            9,
            2,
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
    when(repositories.list(false)).thenReturn(List.of(a));
    when(filter.filterDashboard(anyList())).thenReturn(List.of(a));
    when(stats.repositoryHistoryResponse(eq(1L), anyString()))
        .thenReturn(
            new StatsHistoryResponse(
                KpiScope.REPOSITORY,
                "1",
                Period.D30,
                new DateRange(LocalDate.of(2024, 1, 11), LocalDate.of(2024, 2, 10)),
                new StatsTotals(
                    new StatsMetricTotal(8, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null),
                    new StatsMetricTotal(0, 0, null)),
                List.of(new StatsHistoryPoint(LocalDate.of(2024, 2, 1), 8, 1, 1, 0))));
    BadgeMetricsSnapshot manual =
        service.build(
            BadgeType.TOP_REPOSITORIES,
            new TopRepositoriesConfig(
                1,
                TopRepositoriesConfig.SelectionMode.MANUAL,
                BadgeMetric.STARS,
                List.of(1L, 1L),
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
    assertThat(manual.topRepositories()).hasSize(1);
    assertThat(manual.topRepositories().getFirst().description()).isEmpty();
    assertThat(manual.topRepositories().getFirst().language()).isEmpty();
    assertThat(manual.topRepositories().getFirst().languageColor()).isEqualTo("#8b949e");
    assertThat(manual.topRepositories().getFirst().sparkline()).isNotEmpty();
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
