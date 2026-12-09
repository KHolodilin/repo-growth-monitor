package com.kholodilin.repogrowth.stats.util;

import com.kholodilin.repogrowth.stats.service.AdminStatsHistoryService;

import com.kholodilin.repogrowth.stats.service.StatsReadService;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.stats.model.RepositoryDailyStats;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryPoint;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatsTotalsMathTest {

  private static final LocalDate DAY1 = LocalDate.of(2026, 10, 1);
  private static final LocalDate DAY2 = LocalDate.of(2026, 10, 15);

  @Test
  void repositoryTotalsCompareFirstAndLastPointsInPeriod() {
    RepositoryDailyStats latest = new RepositoryDailyStats(DAY2, 120, 8, 40, 12);
    List<StatsHistoryPoint> points =
        List.of(
            new StatsHistoryPoint(DAY1, 100, 30, 5, 10),
            new StatsHistoryPoint(DAY2, 115, 38, 7, 11));

    StatsReadService.StatsTotals totals = StatsTotalsMath.statsTotals(latest, points, false);

    assertThat(totals.stars().value()).isEqualTo(120);
    assertThat(totals.stars().absoluteChange()).isEqualTo(15);
    assertThat(totals.stars().growthPercent()).isEqualTo(15.0);
    assertThat(totals.forks().absoluteChange()).isEqualTo(8);
    assertThat(totals.watchers().absoluteChange()).isEqualTo(2);
    assertThat(totals.contributors().absoluteChange()).isEqualTo(1);
  }

  @Test
  void allTimeAndSinglePointWindowsSkipComparison() {
    RepositoryDailyStats latest = new RepositoryDailyStats(DAY2, 50, 3, 10, 4);
    List<StatsHistoryPoint> oneDay = List.of(new StatsHistoryPoint(DAY1, 40, 8, 2, 3));

    StatsReadService.StatsTotals allTime = StatsTotalsMath.statsTotals(latest, oneDay, true);
    assertThat(allTime.stars().absoluteChange()).isNull();
    assertThat(allTime.forks().growthPercent()).isNull();

    StatsReadService.StatsTotals shortSeries = StatsTotalsMath.statsTotals(latest, oneDay, false);
    assertThat(shortSeries.stars().absoluteChange()).isNull();
  }

  @Test
  void ownerTotalsUsePublishedTipAndRawWhenSeriesValueMissing() {
    List<StatsHistoryPoint> points =
        List.of(
            new StatsHistoryPoint(DAY1, 10, 2, 1, 1),
            new StatsHistoryPoint(DAY2, null, 4, 2, null));

    StatsReadService.StatsTotals totals =
        StatsTotalsMath.ownerTotals(99, 20, 15, 7, 88, 5, 3, 2, points, false);

    assertThat(totals.stars().value()).isEqualTo(99);
    assertThat(totals.stars().absoluteChange()).isEqualTo(78);
    assertThat(totals.forks().value()).isEqualTo(20);
    assertThat(totals.forks().absoluteChange()).isEqualTo(2);
    assertThat(totals.watchers().absoluteChange()).isEqualTo(1);
    assertThat(totals.contributors().absoluteChange()).isEqualTo(1);
  }

  @Test
  void ownerTotalsWithoutPublishedValueStayNonComparable() {
    List<StatsHistoryPoint> points =
        List.of(new StatsHistoryPoint(DAY1, 1, 1, 1, 1), new StatsHistoryPoint(DAY2, 2, 2, 2, 2));

    StatsReadService.StatsTotals totals =
        StatsTotalsMath.ownerTotals(null, 5, 3, 1, 0, 0, 0, 0, points, false);

    assertThat(totals.stars().value()).isNull();
    assertThat(totals.stars().absoluteChange()).isNull();
    assertThat(totals.forks().value()).isEqualTo(5);
    assertThat(totals.forks().absoluteChange()).isEqualTo(1);
  }

  @Test
  void adminTotalsMirrorComparableRepositoryHistory() {
    RepositoryDailyStats latest = new RepositoryDailyStats(DAY2, 200, 12, 60, 20);
    List<AdminStatsHistoryService.StatsHistoryPoint> points =
        List.of(
            new AdminStatsHistoryService.StatsHistoryPoint(DAY1, 150, 50, 10, 15),
            new AdminStatsHistoryService.StatsHistoryPoint(DAY2, 180, 55, 11, 18));

    AdminStatsHistoryService.StatsTotals totals =
        StatsTotalsMath.adminStatsTotals(latest, points, false);

    assertThat(totals.stars().value()).isEqualTo(200);
    assertThat(totals.stars().absoluteChange()).isEqualTo(30);
    assertThat(totals.forks().absoluteChange()).isEqualTo(5);
    assertThat(totals.watchers().absoluteChange()).isEqualTo(1);
    assertThat(totals.contributors().growthPercent()).isEqualTo(20.0);
  }

  @Test
  void adminTotalsSkipComparisonForAllTimeAndShortSeries() {
    RepositoryDailyStats latest = new RepositoryDailyStats(DAY2, 90, 4, 20, 6);
    List<AdminStatsHistoryService.StatsHistoryPoint> oneDay =
        List.of(new AdminStatsHistoryService.StatsHistoryPoint(DAY1, 80, 18, 3, 5));

    AdminStatsHistoryService.StatsTotals allTime =
        StatsTotalsMath.adminStatsTotals(latest, oneDay, true);
    assertThat(allTime.stars().value()).isEqualTo(90);
    assertThat(allTime.stars().absoluteChange()).isNull();
    assertThat(allTime.forks().growthPercent()).isNull();

    AdminStatsHistoryService.StatsTotals shortSeries =
        StatsTotalsMath.adminStatsTotals(latest, oneDay, false);
    assertThat(shortSeries.stars().absoluteChange()).isNull();
    assertThat(shortSeries.contributors().absoluteChange()).isNull();
  }
}
