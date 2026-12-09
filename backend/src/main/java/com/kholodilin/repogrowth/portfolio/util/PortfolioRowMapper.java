package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.RepositorySignals;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

/** Maps period totals into portfolio repository rows. */
public final class PortfolioRowMapper {

  @FunctionalInterface
  public interface CoverageLookup {
    TrafficCoverage coverage(Set<Long> ids, LocalDate from, LocalDate to);
  }

  private PortfolioRowMapper() {}

  public static RepositoryRow toRow(
      RepositoryPeriodTotals row,
      DashboardPeriod period,
      boolean trafficAllowed,
      boolean statsAllowed,
      Map<Long, Long> previousVisitors,
      Map<Long, CollectionRun> runByRepo,
      Map<Long, List<CollectionJob>> jobsByRun,
      Map<Long, RepositoryHealthService.DiscoverabilityScore> discoverability,
      Map<Long, RepositorySignals> signals,
      Map<Long, TrafficNotice> notices,
      ActivityClassifier activityClassifier,
      CoverageLookup coverageLookup,
      Function<DashboardPeriod, LocalDate> comparisonFrom,
      Function<CollectionJob, JobStatus> jobStatus) {
    TrafficCoverage coverage = currentCoverage(row, period, trafficAllowed, coverageLookup);
    Double growth =
        growth(
            row,
            period,
            trafficAllowed,
            previousVisitors,
            coverage,
            coverageLookup,
            comparisonFrom);
    CollectionRun run = runByRepo.get(row.repositoryId());
    List<JobStatus> jobs = jobs(run, jobsByRun, jobStatus);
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

  private static TrafficCoverage currentCoverage(
      RepositoryPeriodTotals row,
      DashboardPeriod period,
      boolean trafficAllowed,
      CoverageLookup coverageLookup) {
    return trafficAllowed
        ? coverageLookup.coverage(Set.of(row.repositoryId()), period.from(), period.to())
        : new TrafficCoverage(0, 0);
  }

  private static Double growth(
      RepositoryPeriodTotals row,
      DashboardPeriod period,
      boolean trafficAllowed,
      Map<Long, Long> previousVisitors,
      TrafficCoverage coverage,
      CoverageLookup coverageLookup,
      Function<DashboardPeriod, LocalDate> comparisonFrom) {
    if (!trafficAllowed) {
      return null;
    }
    TrafficCoverage previousCoverage =
        period.allTime()
            ? null
            : coverageLookup.coverage(
                Set.of(row.repositoryId()), comparisonFrom.apply(period), period.previousTo());
    if (!AdminTrafficService.comparable(coverage, previousCoverage)) {
      return null;
    }
    return GrowthMath.percent(
        row.uniqueVisitors(), previousVisitors.getOrDefault(row.repositoryId(), 0L));
  }

  private static List<JobStatus> jobs(
      CollectionRun run,
      Map<Long, List<CollectionJob>> jobsByRun,
      Function<CollectionJob, JobStatus> jobStatus) {
    if (run == null) {
      return List.of();
    }
    return jobsByRun.getOrDefault(run.id(), List.of()).stream().map(jobStatus).toList();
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
