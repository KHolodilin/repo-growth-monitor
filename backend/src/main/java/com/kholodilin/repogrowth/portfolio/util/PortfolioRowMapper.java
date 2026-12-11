package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.RepositorySignals;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.common.model.GrowthMath;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.JobStatus;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.RepositoryRow;
import com.kholodilin.repogrowth.traffic.model.RepositoryPeriodTotals;
import com.kholodilin.repogrowth.traffic.model.TrafficCoverage;
import com.kholodilin.repogrowth.traffic.model.TrafficNotice;
import com.kholodilin.repogrowth.traffic.service.AdminTrafficService;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Maps period totals into portfolio repository rows. */
public final class PortfolioRowMapper {

  private static final TrafficCoverage NO_COVERAGE = new TrafficCoverage(0, 0);

  private PortfolioRowMapper() {}

  public static RepositoryRow toRow(
      RepositoryPeriodTotals row,
      DashboardPeriod period,
      boolean trafficAllowed,
      boolean statsAllowed,
      Map<Long, Long> previousVisitors,
      Map<Long, CollectionRun> runByRepo,
      Map<Long, List<JobStatus>> jobsByRun,
      Map<Long, RepositoryHealthService.DiscoverabilityScore> discoverability,
      Map<Long, RepositorySignals> signals,
      Map<Long, TrafficNotice> notices,
      ActivityClassifier activityClassifier,
      Map<Long, TrafficCoverage> currentCoverageByRepo,
      Map<Long, TrafficCoverage> previousCoverageByRepo) {
    TrafficCoverage coverage =
        trafficAllowed
            ? currentCoverageByRepo.getOrDefault(row.repositoryId(), NO_COVERAGE)
            : NO_COVERAGE;
    Double growth =
        growth(row, period, trafficAllowed, previousVisitors, coverage, previousCoverageByRepo);
    CollectionRun run = runByRepo.get(row.repositoryId());
    List<JobStatus> jobs = jobs(run, jobsByRun);
    Instant activityAt = row.lastCommitAt() != null ? row.lastCommitAt() : row.githubPushedAt();
    ActivityStatus activityStatus = activityClassifier.classify(row.archived(), activityAt);
    RepositoryHealthService.DiscoverabilityScore score =
        score(discoverability.get(row.repositoryId()));
    return new RepositoryRow(
        row.repositoryId(),
        row.fullName(),
        metricOrNull(trafficAllowed, coverage, row.uniqueVisitors()),
        metricOrNull(trafficAllowed, coverage, row.views()),
        metricOrNull(trafficAllowed, coverage, row.clones()),
        statsAllowed ? row.stars() : null,
        statsAllowed ? row.forks() : null,
        growth,
        run == null ? null : run.status().name(),
        jobs,
        row.archived(),
        activityAt,
        activityStatus.name(),
        score.passed(),
        score.total(),
        accessible(signals.get(row.repositoryId())),
        trafficMissing(signals.get(row.repositoryId())),
        notices.get(row.repositoryId()));
  }

  private static Double growth(
      RepositoryPeriodTotals row,
      DashboardPeriod period,
      boolean trafficAllowed,
      Map<Long, Long> previousVisitors,
      TrafficCoverage coverage,
      Map<Long, TrafficCoverage> previousCoverageByRepo) {
    if (!trafficAllowed) {
      return null;
    }
    TrafficCoverage previousCoverage =
        period.allTime() ? null : previousCoverageByRepo.get(row.repositoryId());
    if (!AdminTrafficService.comparable(coverage, previousCoverage)) {
      return null;
    }
    return GrowthMath.percent(
        row.uniqueVisitors(), previousVisitors.getOrDefault(row.repositoryId(), 0L));
  }

  private static List<JobStatus> jobs(CollectionRun run, Map<Long, List<JobStatus>> jobsByRun) {
    if (run == null) {
      return List.of();
    }
    return jobsByRun.getOrDefault(run.id(), List.of());
  }

  private static Long metricOrNull(boolean trafficAllowed, TrafficCoverage coverage, long value) {
    return !trafficAllowed || coverage.observedDays() == 0 ? null : value;
  }

  public static boolean accessible(RepositorySignals signals) {
    return signals == null || signals.accessible();
  }

  public static boolean trafficMissing(RepositorySignals signals) {
    return signals != null && signals.trafficPermissionMissing();
  }

  private static RepositoryHealthService.DiscoverabilityScore score(
      RepositoryHealthService.DiscoverabilityScore score) {
    return score == null ? new RepositoryHealthService.DiscoverabilityScore(null, null) : score;
  }
}
