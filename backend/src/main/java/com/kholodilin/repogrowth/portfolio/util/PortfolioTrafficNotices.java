package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.traffic.model.LatestTrafficDate;
import com.kholodilin.repogrowth.traffic.model.StoredTrafficDay;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJobStatus;
import com.kholodilin.repogrowth.traffic.model.TrafficNotice;
import com.kholodilin.repogrowth.traffic.util.TrafficCompleteness;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds per-repository traffic completeness notices for portfolio rows. */
public final class PortfolioTrafficNotices {

  private PortfolioTrafficNotices() {}

  /** Notices from batch-loaded traffic facts; callers load {@code storedDays} etc. once. */
  public static Map<Long, TrafficNotice> build(
      DashboardPeriod period,
      List<Repository> tracked,
      LocalDate today,
      boolean windowOpen,
      List<StoredTrafficDay> storedDays,
      List<LatestTrafficDate> latestDates,
      Map<Long, CollectionJob> trafficJobsByRepository) {
    if (tracked.isEmpty()) {
      return Map.of();
    }
    Map<Long, Set<LocalDate>> stored = new HashMap<>();
    for (StoredTrafficDay day : storedDays) {
      stored.computeIfAbsent(day.repositoryId(), id -> new HashSet<>()).add(day.date());
    }
    Map<Long, LocalDate> latest = new HashMap<>();
    for (LatestTrafficDate day : latestDates) {
      if (day.date() != null) {
        latest.put(day.repositoryId(), day.date());
      }
    }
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
              TrafficCompleteness.jobState(
                  trafficJob(trafficJobsByRepository.get(repository.id()))));
      if (notice == null) {
        continue;
      }
      notices.put(
          repository.id(),
          new TrafficNotice(notice.reason().name(), notice.date(), notice.lastTrafficDate()));
    }
    return notices;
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
