package com.kholodilin.repogrowth.traffic.service;

import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJobStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import com.kholodilin.repogrowth.traffic.util.PortfolioTrafficCompleteness;

/**
 * A stored zero is a real zero. A missing row is not a zero. The collection run is for today.
 * Traffic completeness is for yesterday.
 */
public final class TrafficCompleteness {

  public enum Reason {
    GITHUB_DATA_MISSING,
    COLLECTION_NOT_EXECUTED,
    COLLECTION_FAILED,
    MISSING_DAY
  }

  public enum TrafficJobState {
    ABSENT,
    IN_PROGRESS,
    SUCCEEDED,
    FAILED
  }

  public record Notice(Reason reason, LocalDate date, LocalDate lastTrafficDate) {}

  private TrafficCompleteness() {}

  public static TrafficJobState jobState(TrafficCollectionJob job) {
    if (job == null) {
      return TrafficJobState.ABSENT;
    }
    return jobState(job.status(), job.completedAt(), job.errorCode(), job.errorMessage());
  }

  static TrafficJobState jobState(
      TrafficCollectionJobStatus status,
      Instant completedAt,
      String errorCode,
      String errorMessage) {
    if (status == TrafficCollectionJobStatus.FAILED) {
      return TrafficJobState.FAILED;
    }
    if (status == TrafficCollectionJobStatus.SUCCESS) {
      return TrafficJobState.SUCCEEDED;
    }
    if (completedAt != null && blank(errorCode) && blank(errorMessage)) {
      return TrafficJobState.SUCCEEDED;
    }
    return TrafficJobState.IN_PROGRESS;
  }

  /**
   * Repository-page status. Null means the traffic job is fine, or today's run has not had a chance
   * to finish.
   */
  public static Notice status(
      LocalDate today, boolean windowOpen, boolean yesterdayStored, TrafficJobState job) {
    if (job == TrafficJobState.FAILED) {
      return new Notice(Reason.COLLECTION_FAILED, today, null);
    }
    if (job == TrafficJobState.ABSENT && !windowOpen) {
      return new Notice(Reason.COLLECTION_NOT_EXECUTED, today, null);
    }
    if (job == TrafficJobState.SUCCEEDED && !yesterdayStored) {
      return new Notice(Reason.GITHUB_DATA_MISSING, today.minusDays(1), null);
    }
    return null;
  }

  /**
   * One portfolio notice for the selected period. A failure or a missed run counts only when today
   * is in the period. A missing stored day counts when that day is in the period and is not today.
   */
  public static Notice portfolio(
      LocalDate today,
      boolean windowOpen,
      LocalDate periodFrom,
      LocalDate periodTo,
      Set<LocalDate> storedInPeriod,
      LocalDate lastStored,
      TrafficJobState job) {
    return PortfolioTrafficCompleteness.portfolio(
        today, windowOpen, periodFrom, periodTo, storedInPeriod, lastStored, job);
  }

  /** Cap a requested end date at yesterday (published traffic is never “today”). */
  public static LocalDate publishedEnd(LocalDate to, LocalDate yesterday) {
    return to.isBefore(yesterday) ? to : yesterday;
  }

  /** Previous-window start aligned to the length of {@code [period.from(), end]}. */
  public static LocalDate comparisonFrom(DashboardPeriod period, LocalDate end) {
    long days = ChronoUnit.DAYS.between(period.from(), end) + 1;
    return period.previousTo().minusDays(Math.max(0, days - 1));
  }

  /**
   * KPI end date for multi-day periods: when yesterday is not fully observed yet, use the prior day
   * so incomplete T−1 does not silently shrink the window.
   */
  public static LocalDate trafficKpiEnd(
      DashboardPeriod period, LocalDate publishedEnd, boolean endDayFullyObserved) {
    if (period.allTime() || "1d".equals(period.value()) || publishedEnd.isBefore(period.from())) {
      return publishedEnd;
    }
    if (!endDayFullyObserved) {
      LocalDate prior = publishedEnd.minusDays(1);
      return prior.isBefore(period.from()) ? publishedEnd : prior;
    }
    return publishedEnd;
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }
}
