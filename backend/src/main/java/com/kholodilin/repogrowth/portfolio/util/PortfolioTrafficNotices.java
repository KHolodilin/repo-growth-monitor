package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionJobType;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.service.CollectionTrafficProbe;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.traffic.model.LatestTrafficDate;
import com.kholodilin.repogrowth.traffic.model.StoredTrafficDay;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJobStatus;
import com.kholodilin.repogrowth.traffic.model.TrafficNotice;
import com.kholodilin.repogrowth.traffic.service.TrafficCompleteness;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Builds per-repository traffic completeness notices for portfolio rows. */
public final class PortfolioTrafficNotices {

  private PortfolioTrafficNotices() {}

  public static Map<Long, TrafficNotice> build(
      DashboardPeriod period,
      List<Repository> tracked,
      LocalDate today,
      boolean windowOpen,
      TrafficReadService trafficReads,
      CollectionTrafficProbe collections) {
    if (tracked.isEmpty()) {
      return Map.of();
    }
    Map<Long, Set<LocalDate>> stored = new HashMap<>();
    for (StoredTrafficDay day : trafficReads.trackedTrafficDays(period.from(), period.to())) {
      stored.computeIfAbsent(day.repositoryId(), id -> new HashSet<>()).add(day.date());
    }
    Map<Long, LocalDate> latest = new HashMap<>();
    for (LatestTrafficDate day : trafficReads.latestTrackedTrafficDates()) {
      if (day.date() != null) {
        latest.put(day.repositoryId(), day.date());
      }
    }
    Map<Long, CollectionJob> trafficJobs = trafficJobs(today, tracked, collections);
    Map<Long, TrafficNotice> notices = new HashMap<>();
    for (Repository repository : tracked) {
      TrafficCompleteness.Notice notice =
          TrafficCompleteness.portfolio(
              today,
              windowOpen,
              period.from(),
              period.to(),
              stored.getOrDefault(repository.id(), Set.of()),
              latest.get(repository.id()),
              TrafficCompleteness.jobState(trafficJob(trafficJobs.get(repository.id()))));
      if (notice == null) {
        continue;
      }
      notices.put(
          repository.id(),
          new TrafficNotice(notice.reason().name(), notice.date(), notice.lastTrafficDate()));
    }
    return notices;
  }

  private static Map<Long, CollectionJob> trafficJobs(
      LocalDate today, List<Repository> tracked, CollectionTrafficProbe collections) {
    Map<Long, CollectionJob> trafficJobs = new HashMap<>();
    Set<Long> ids = tracked.stream().map(Repository::id).collect(Collectors.toSet());
    List<Long> runIds =
        collections.trackedOn(today).stream()
            .filter(run -> ids.contains(run.repositoryId()))
            .map(CollectionRun::id)
            .toList();
    for (CollectionJob job : collections.findByRunIds(runIds)) {
      if (job.jobType() == CollectionJobType.TRAFFIC) {
        trafficJobs.put(job.repositoryId(), job);
      }
    }
    return trafficJobs;
  }

  private static TrafficCollectionJob trafficJob(CollectionJob job) {
    if (job == null) {
      return null;
    }
    return new TrafficCollectionJob(
        job.id(),
        job.collectionRunId(),
        job.repositoryId(),
        job.jobType().name(),
        TrafficCollectionJobStatus.valueOf(job.status().name()),
        job.attempt(),
        job.startedAt(),
        job.completedAt(),
        job.errorCode(),
        job.errorMessage());
  }
}
