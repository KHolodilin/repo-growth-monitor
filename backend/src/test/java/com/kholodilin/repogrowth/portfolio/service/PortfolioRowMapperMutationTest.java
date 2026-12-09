package com.kholodilin.repogrowth.portfolio.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.RepositorySignals;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionJobStatus;
import com.kholodilin.repogrowth.collection.model.CollectionJobType;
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
    ActivityClassifier activity = mock(ActivityClassifier.class);
    when(activity.classify(anyBoolean(), any())).thenReturn(ActivityStatus.ACTIVE);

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
            activity,
            (ids, from, to) -> new TrafficCoverage(7, 7),
            period -> period.from().minusDays(7),
            job -> new JobStatus(job.jobType().name(), job.status().name(), null));

    assertThat(denied.visitors()).isNull();
    assertThat(denied.views()).isNull();
    assertThat(denied.clones()).isNull();
    assertThat(denied.stars()).isNull();
    assertThat(denied.forks()).isNull();
    assertThat(denied.growthPercent()).isNull();
    assertThat(denied.jobs()).isEmpty();
    assertThat(denied.collectionStatus()).isNull();
  }

  @Test
  void mapsTrafficGrowthJobsAndDiscoverabilityWhenAllowed() {
    RepositoryPeriodTotals row = totals(13L, "acme/demo", 40, 12, 3, 21, 4);
    CollectionRun run =
        new CollectionRun(9L, 13L, TODAY, CollectionRunStatus.SUCCESS, 2, 2, 0, NOW, NOW);
    CollectionJob job =
        new CollectionJob(
            1L,
            9L,
            13L,
            CollectionJobType.REFERRERS,
            TODAY,
            CollectionJobStatus.SUCCESS,
            1,
            null,
            null,
            null,
            NOW,
            NOW,
            null,
            null);
    ActivityClassifier activity = mock(ActivityClassifier.class);
    when(activity.classify(anyBoolean(), any())).thenReturn(ActivityStatus.ACTIVE);
    RepositorySignals signals = new RepositorySignals(true, false);

    var mapped =
        PortfolioRowMapper.toRow(
            row,
            DashboardPeriod.of("7d", TODAY, TODAY.minusDays(30)),
            true,
            true,
            Map.of(13L, 10L),
            Map.of(13L, run),
            Map.of(9L, List.of(job)),
            Map.of(13L, new RepositoryHealthService.DiscoverabilityScore(3, 5)),
            Map.of(13L, signals),
            Map.of(),
            activity,
            (ids, from, to) -> new TrafficCoverage(7, 7),
            period -> period.from().minusDays(7),
            j -> new JobStatus("REFERRERS", "SUCCESS", null));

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
    ActivityClassifier activity = mock(ActivityClassifier.class);
    when(activity.classify(anyBoolean(), any())).thenReturn(ActivityStatus.ACTIVE);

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
            activity,
            (ids, from, to) -> new TrafficCoverage(0, 0),
            period -> period.from().minusDays(7),
            job -> new JobStatus(job.jobType().name(), job.status().name(), null));
    assertThat(zeroCoverage.visitors()).isNull();
    assertThat(zeroCoverage.growthPercent()).isNull();
    assertThat(zeroCoverage.accessible()).isTrue();
    assertThat(zeroCoverage.trafficPermissionMissing()).isFalse();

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
            activity,
            (ids, from, to) -> new TrafficCoverage(7, 7),
            period -> period.from().minusDays(7),
            job -> new JobStatus(job.jobType().name(), job.status().name(), null));
    assertThat(allTime.growthPercent()).isNull();
  }

  private static RepositoryPeriodTotals totals(
      long id, String fullName, long views, long visitors, long clones, int stars, int forks) {
    return new RepositoryPeriodTotals(
        id, fullName, visitors, views, clones, stars, forks, false, NOW, NOW);
  }
}
