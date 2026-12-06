package com.kholodilin.repogrowth.stats.service;

import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.stats.repository.StatsJdbcRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stats-owned persistence for daily stats and contributor logins. */
@Service
public class StatsSnapshotApply {
  private final StatsJdbcRepository stats;

  public StatsSnapshotApply(StatsJdbcRepository stats) {
    this.stats = stats;
  }

  @Transactional
  public void applyDaily(
      long repositoryId,
      LocalDate businessDate,
      int stars,
      Integer watchers,
      int forks,
      int openIssues,
      int contributors,
      List<String> contributorLogins) {
    stats.upsertDailyStats(
        repositoryId, businessDate, stars, watchers, forks, openIssues, contributors);
    if (contributorLogins != null)
      stats.replaceContributorLogins(repositoryId, businessDate, contributorLogins);
  }

  public static int metric(Snapshot snapshot, Metric metric, int fallback) {
    Long value = snapshot.metrics().get(metric);
    return value == null ? fallback : Math.toIntExact(value);
  }

  /** Prefer measured metric; otherwise keep the previous known tip (including null = unknown). */
  public static Integer metricOrPrevious(Snapshot snapshot, Metric metric, Integer previous) {
    Long value = snapshot.metrics().get(metric);
    if (value == null) {
      return previous;
    }
    return Math.toIntExact(value);
  }
}
