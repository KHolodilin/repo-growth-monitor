package com.kholodilin.repogrowth.portfolio.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.RepositorySignals;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.model.CollectionRunStatus;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.JobStatus;
import com.kholodilin.repogrowth.portfolio.util.PortfolioRowMapper;
import com.kholodilin.repogrowth.traffic.model.RepositoryPeriodTotals;
import com.kholodilin.repogrowth.traffic.model.TrafficCoverage;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PortfolioRowMapperMutationTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);
  private static final Instant NOW = Instant.parse("2026-10-19T12:00:00Z");

  @Test
  void hidesTrafficAndStatsWhenModulesDeniedAndSkipsGrowthWithoutTraffic() {
    RepositoryPeriodTotals row = totals(13L, "acme/demo", 40, 12, 3, 21, 4);

    var denied =
        PortfolioRowMapper.toRow(
            row,
            DashboardPeriod.of("7d", TODAY, TODAY.minusDays(30)),
            false,
            false,
            Map.of(13L, 10L),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            ActivityStatus.ACTIVE,
            Map.of(13L, new TrafficCoverage(7, 7)),
            Map.of(13L, new TrafficCoverage(7, 7)));

    assertThat(denied.visitors()).isNull();
    assertThat(denied.views()).isNull();
    assertThat(denied.clones()).isNull();
    assertThat(denied.stars()).isNull();
    assertThat(denied.forks()).isNull();
    assertThat(denied.growthPercent()).isNull();
    assertThat(denied.jobs()).isEmpty();
    assertThat(denied.collectionStatus()).isNull();
    assertThat(denied.activityStatus()).isEqualTo("ACTIVE");
  }

  @Test
  void mapsTrafficGrowthJobsAndDiscoverabilityWhenAllowed() {
    RepositoryPeriodTotals row = totals(13L, "acme/demo", 40, 12, 3, 21, 4);
    CollectionRun run =
        new CollectionRun(9L, 13L, TODAY, CollectionRunStatus.SUCCESS, 2, 2, 0, NOW, NOW);
    RepositorySignals signals = new RepositorySignals(true, false);

    var mapped =
        PortfolioRowMapper.toRow(
            row,
            DashboardPeriod.of("7d", TODAY, TODAY.minusDays(30)),
            true,
            true,
            Map.of(13L, 10L),
            Map.of(13L, run),
            Map.of(9L, List.of(new JobStatus("REFERRERS", "SUCCESS", null))),
            Map.of(13L, new RepositoryHealthService.DiscoverabilityScore(3, 5)),
            Map.of(13L, signals),
            Map.of(),
            ActivityStatus.ACTIVE,
            Map.of(13L, new TrafficCoverage(7, 7)),
            Map.of(13L, new TrafficCoverage(7, 7)));

    assertThat(mapped.visitors()).isEqualTo(12L);
    assertThat(mapped.views()).isEqualTo(40L);
    assertThat(mapped.clones()).isEqualTo(3L);
    assertThat(mapped.stars()).isEqualTo(21);
    assertThat(mapped.forks()).isEqualTo(4);
    assertThat(mapped.growthPercent()).isNotNull();
    assertThat(mapped.collectionStatus()).isEqualTo("SUCCESS");
    assertThat(mapped.jobs()).hasSize(1);
    assertThat(mapped.discoverabilityPassed()).isEqualTo(3);
    assertThat(mapped.discoverabilityTotal()).isEqualTo(5);
    assertThat(mapped.accessible()).isTrue();
    assertThat(mapped.trafficPermissionMissing()).isFalse();
  }

  @Test
  void zeroObservedCoverageAndAllTimeSkipGrowthAndNullSignalsDefaultAccess() {
    RepositoryPeriodTotals row = totals(13L, "acme/demo", 40, 12, 3, 21, 4);

    var zeroCoverage =
        PortfolioRowMapper.toRow(
            row,
            DashboardPeriod.of("7d", TODAY, TODAY.minusDays(30)),
            true,
            true,
            Map.of(13L, 10L),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            ActivityStatus.LOW_ACTIVITY,
            Map.of(13L, new TrafficCoverage(0, 7)),
            Map.of(13L, new TrafficCoverage(7, 7)));
    assertThat(zeroCoverage.visitors()).isNull();
    assertThat(zeroCoverage.growthPercent()).isNull();
    assertThat(zeroCoverage.accessible()).isTrue();
    assertThat(zeroCoverage.trafficPermissionMissing()).isFalse();
    assertThat(zeroCoverage.activityStatus()).isEqualTo("LOW_ACTIVITY");

    var allTime =
        PortfolioRowMapper.toRow(
            row,
            DashboardPeriod.of("all", TODAY, TODAY.minusDays(30)),
            true,
            true,
            Map.of(13L, 10L),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            ActivityStatus.INACTIVE,
            Map.of(13L, new TrafficCoverage(7, 7)),
            Map.of(13L, new TrafficCoverage(7, 7)));
    assertThat(allTime.growthPercent()).isNull();
    assertThat(allTime.activityStatus()).isEqualTo("INACTIVE");
  }

  @Test
  void partialOrMissingPreviousCoverageSuppressesGrowthButKeepsCurrentMetrics() {
    RepositoryPeriodTotals row = totals(13L, "acme/demo", 40, 12, 3, 21, 4);
    DashboardPeriod week = DashboardPeriod.of("7d", TODAY, TODAY.minusDays(30));

    for (Map<Long, TrafficCoverage> previous :
        List.of(Map.<Long, TrafficCoverage>of(), Map.of(13L, new TrafficCoverage(3, 7)))) {
      var mapped =
          PortfolioRowMapper.toRow(
              row,
              week,
              true,
              true,
              Map.of(13L, 10L),
              Map.of(),
              Map.of(),
              Map.of(),
              Map.of(),
              Map.of(),
              ActivityStatus.ACTIVE,
              Map.of(13L, new TrafficCoverage(7, 7)),
              previous);
      assertThat(mapped.growthPercent()).isNull();
      assertThat(mapped.visitors()).isEqualTo(12L);
    }
  }

  @Test
  void partialCurrentCoverageStillExposesObservedTotalsWithoutGrowth() {
    RepositoryPeriodTotals row = totals(13L, "acme/demo", 0, 0, 0, 21, 4);

    var mapped =
        PortfolioRowMapper.toRow(
            row,
            DashboardPeriod.of("7d", TODAY, TODAY.minusDays(30)),
            true,
            true,
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            ActivityStatus.ACTIVE,
            Map.of(13L, new TrafficCoverage(2, 7)),
            Map.of(13L, new TrafficCoverage(7, 7)));

    assertThat(mapped.visitors()).isZero();
    assertThat(mapped.views()).isZero();
    assertThat(mapped.clones()).isZero();
    assertThat(mapped.growthPercent()).isNull();
  }

  @Test
  void preservesArchivedActivityStatusFromCaller() {
    RepositoryPeriodTotals row =
        new RepositoryPeriodTotals(13L, "acme/demo", 1, 1, 0, 1, 0, true, null, null);
    var mapped =
        PortfolioRowMapper.toRow(
            row,
            DashboardPeriod.of("7d", TODAY, TODAY.minusDays(30)),
            true,
            true,
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            ActivityStatus.ARCHIVED,
            Map.of(13L, new TrafficCoverage(7, 7)),
            Map.of(13L, new TrafficCoverage(7, 7)));
    assertThat(mapped.archived()).isTrue();
    assertThat(mapped.activityStatus()).isEqualTo("ARCHIVED");
    assertThat(mapped.activityAt()).isNull();
  }

  private static RepositoryPeriodTotals totals(
      long id, String fullName, long views, long visitors, long clones, int stars, int forks) {
    return new RepositoryPeriodTotals(
        id, fullName, visitors, views, clones, stars, forks, false, NOW, NOW);
  }
}
