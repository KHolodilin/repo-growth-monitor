package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionJobType;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.service.CollectionTrafficProbe;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.JobStatus;
import com.kholodilin.repogrowth.portfolio.util.PortfolioTrafficNotices;
import com.kholodilin.repogrowth.traffic.model.TrafficCoverage;
import com.kholodilin.repogrowth.traffic.model.TrafficNotice;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import com.kholodilin.repogrowth.traffic.util.TrafficCompleteness;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Batch traffic/collection reads for portfolio dashboard assembly. */
@RequiredArgsConstructor
@Service
public class PortfolioDashboardBatchReads {
  private final TrafficReadService trafficReads;
  private final CollectionTrafficProbe collections;
  private final PlanningWindow planningWindow;
  private final Clock clock;

  public TrafficTotals sumVisibleTotals(
      LocalDate fromInclusive, LocalDate toInclusive, Set<Long> repositoryIds) {
    long views = 0;
    long uniqueVisitors = 0;
    long clones = 0;
    long uniqueCloners = 0;
    if (!repositoryIds.isEmpty()) {
      for (TrafficTotals totals :
          trafficReads.totalsByRepository(repositoryIds, fromInclusive, toInclusive).values()) {
        views += totals.views();
        uniqueVisitors += totals.uniqueVisitors();
        clones += totals.clones();
        uniqueCloners += totals.uniqueCloners();
      }
    }
    return new TrafficTotals(views, uniqueVisitors, clones, uniqueCloners);
  }

  public TrafficTotals currentTotals(
      boolean fullPortfolio, LocalDate from, LocalDate end, Set<Long> trafficIds) {
    if (fullPortfolio) {
      return trafficReads.portfolioTotalsInRange(from, end);
    }
    return sumVisibleTotals(from, end, trafficIds);
  }

  public TrafficTotals previousTotals(
      DashboardPeriod period, boolean fullPortfolio, LocalDate previousFrom, Set<Long> trafficIds) {
    if (period.allTime()) {
      return new TrafficTotals(0, 0, 0, 0);
    }
    if (fullPortfolio) {
      return trafficReads.portfolioTotalsInRange(previousFrom, period.previousTo());
    }
    return sumVisibleTotals(previousFrom, period.previousTo(), trafficIds);
  }

  public Map<Long, List<JobStatus>> jobStatusesByRun(List<CollectionRun> latestRuns) {
    if (latestRuns.isEmpty()) {
      return Map.of();
    }
    return collections.findByRunIds(latestRuns.stream().map(CollectionRun::id).toList()).stream()
        .collect(
            Collectors.groupingBy(
                CollectionJob::collectionRunId,
                Collectors.mapping(PortfolioDashboardService::jobStatus, Collectors.toList())));
  }

  public Map<Long, TrafficNotice> trafficNotices(DashboardPeriod period, List<Repository> tracked) {
    if (tracked.isEmpty()) {
      return Map.of();
    }
    LocalDate today = LocalDate.now(clock);
    return PortfolioTrafficNotices.build(
        period,
        tracked,
        today,
        planningWindow.isOpen(),
        trafficReads.trackedTrafficDays(period.from(), period.to()),
        trafficReads.latestTrackedTrafficDates(),
        trafficJobsByRepository(today, tracked));
  }

  public Map<Long, CollectionJob> trafficJobsByRepository(
      LocalDate today, List<Repository> tracked) {
    Set<Long> ids = tracked.stream().map(Repository::id).collect(Collectors.toSet());
    List<Long> runIds =
        collections.trackedOn(today).stream()
            .filter(run -> ids.contains(run.repositoryId()))
            .map(CollectionRun::id)
            .toList();
    Map<Long, CollectionJob> trafficJobs = new HashMap<>();
    for (CollectionJob job : collections.findByRunIds(runIds)) {
      if (job.jobType() == CollectionJobType.TRAFFIC) {
        trafficJobs.put(job.repositoryId(), job);
      }
    }
    return trafficJobs;
  }

  public Map<Long, TrafficCoverage> coverageByRepository(
      Set<Long> ids, LocalDate from, LocalDate to) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    LocalDate end = publishedEnd(to);
    long days = Math.max(0, ChronoUnit.DAYS.between(from, end) + 1);
    Map<Long, Long> observed = trafficReads.observedDaysByRepository(ids, from, end);
    Map<Long, TrafficCoverage> coverage = new HashMap<>();
    for (Long id : ids) {
      coverage.put(id, new TrafficCoverage(observed.getOrDefault(id, 0L), days));
    }
    return coverage;
  }

  public LocalDate publishedEnd(LocalDate to) {
    return TrafficCompleteness.publishedEnd(to, LocalDate.now(clock).minusDays(1));
  }
}
