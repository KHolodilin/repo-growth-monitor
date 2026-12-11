package com.kholodilin.repogrowth.stats.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kholodilin.repogrowth.common.model.kpi.DataStatus;
import com.kholodilin.repogrowth.common.model.kpi.KpiChange;
import com.kholodilin.repogrowth.common.model.kpi.KpiScope;
import com.kholodilin.repogrowth.common.model.kpi.KpiValue;
import com.kholodilin.repogrowth.common.model.kpi.Unit;
import com.kholodilin.repogrowth.common.model.period.ComparisonRange;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.common.model.period.DateRange;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.common.model.period.PeriodRanges;
import com.kholodilin.repogrowth.common.util.PeriodParser;
import com.kholodilin.repogrowth.stats.model.RepositoryDailyStats;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.model.StatsKpiResponse;
import com.kholodilin.repogrowth.stats.repository.StatsJdbcRepository;
import com.kholodilin.repogrowth.stats.util.OwnerStatsHistoryBuilder;
import com.kholodilin.repogrowth.stats.util.StatsTotalsMath;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Resource-API Stats reads. Stars/forks/watchers/contributors are tip levels at period end — not
 * summed traffic-style windows. Owner aggregates only include readable repositories. Access checks
 * belong in the controller.
 */
@RequiredArgsConstructor
@Service
public class StatsReadService {

  private final StatsJdbcRepository stats;
  private final Clock clock;

  public StatsKpiResponse repositoryKpi(long repositoryId, String periodParam) {
    History history = repositoryHistory(repositoryId, periodParam);
    return toKpi(KpiScope.REPOSITORY, Long.toString(repositoryId), history);
  }

  public StatsKpiResponse ownerKpi(
      long ownerId, List<Long> readableRepositoryIds, String periodParam) {
    History history = ownerHistory(readableRepositoryIds, periodParam);
    return toKpi(KpiScope.OWNER, Long.toString(ownerId), history);
  }

  public StatsHistoryResponse repositoryHistoryResponse(long repositoryId, String periodParam) {
    History history = repositoryHistory(repositoryId, periodParam);
    return new StatsHistoryResponse(
        KpiScope.REPOSITORY,
        Long.toString(repositoryId),
        history.period(),
        history.range(),
        history.totals(),
        history.points());
  }

  public StatsHistoryResponse ownerHistoryResponse(
      long ownerId, List<Long> readableRepositoryIds, String periodParam) {
    History history = ownerHistory(readableRepositoryIds, periodParam);
    return new StatsHistoryResponse(
        KpiScope.OWNER,
        Long.toString(ownerId),
        history.period(),
        history.range(),
        history.totals(),
        history.points());
  }

  /** Portfolio dashboard: tip stars delta since period start across tracked repositories. */
  public Long starsChangeSince(LocalDate fromInclusive) {
    return stats.starsChangeSince(fromInclusive);
  }

  /** Portfolio dashboard: tip stars delta scoped to an explicit repository id set. */
  public Long starsChangeSince(LocalDate fromInclusive, Set<Long> repositoryIds) {
    return stats.starsChangeSince(fromInclusive, repositoryIds);
  }

  /** Portfolio stats series rows for tracked repositories in the window. */
  public List<RepositoryStatDay> trackedDailyStats(LocalDate fromInclusive, LocalDate toInclusive) {
    return stats.trackedDailyStats(fromInclusive, toInclusive);
  }

  /** Earliest stored daily-stats date for a repository, if any. */
  public Optional<LocalDate> earliestDailyStatsDate(long repositoryId) {
    return stats.earliestDailyStatsDate(repositoryId);
  }

  /** Per-repo tip stats on or before {@code asOf} for tracked repositories. */
  public List<RepositoryStatDay> latestTrackedDailyStatsOnOrBefore(LocalDate asOf) {
    return stats.latestTrackedDailyStatsOnOrBefore(asOf);
  }

  private History repositoryHistory(long repositoryId, String periodParam) {
    DashboardPeriod period = periodForStats(List.of(repositoryId), periodParam);
    List<RepositoryDailyStats> raw =
        stats.dailyStatsHistory(repositoryId, period.allTime() ? null : period.from());
    List<StatsHistoryPoint> points =
        raw.stream()
            .filter(day -> !day.statDate().isAfter(period.to()))
            .map(day ->
                new StatsHistoryPoint(
                    day.statDate(), day.stars(), day.forks(), day.watchers(), day.contributors()))
            .toList();
    RepositoryDailyStats tip =
        stats.latestDailyStatsOnOrBefore(repositoryId, period.to()).orElse(null);
    StatsTotals totals = statsTotals(tip, points, period.allTime());
    Period resolved = PeriodParser.parse(period.value());
    DateRange range = new DateRange(period.from(), period.to());
    return new History(resolved, range, totals, points);
  }

  private History ownerHistory(List<Long> repositoryIds, String periodParam) {
    DashboardPeriod period = periodForStats(repositoryIds, periodParam);
    OwnerStatsHistoryBuilder.History built =
        OwnerStatsHistoryBuilder.build(
            repositoryIds,
            period,
            stats.dailyStats(repositoryIds, period.from(), period.to()),
            stats.latestDailyStatsOnOrBefore(repositoryIds, period.to()));
    return new History(built.period(), built.range(), built.totals(), built.points());
  }

  private StatsKpiResponse toKpi(KpiScope scope, String scopeId, History history) {
    ComparisonRange comparison =
        history.period().allTime() ? null : PeriodRanges.comparison(history.range()).orElse(null);
    return new StatsKpiResponse(
        scope,
        scopeId,
        history.period(),
        history.range(),
        comparison,
        new StatsKpiResponse.Metrics(
            toKpiValue(history.totals().stars()),
            toKpiValue(history.totals().forks()),
            toKpiValue(history.totals().watchers()),
            toKpiValue(history.totals().contributors())));
  }

  private static KpiValue toKpiValue(StatsMetricTotal metric) {
    if (metric.value() == null) {
      return new KpiValue(null, Unit.COUNT, DataStatus.MISSING, null, null, null);
    }
    KpiChange change = null;
    if (metric.absoluteChange() != null || metric.growthPercent() != null) {
      change =
          new KpiChange(
              metric.absoluteChange() == null ? null : BigDecimal.valueOf(metric.absoluteChange()),
              metric.growthPercent() == null ? null : BigDecimal.valueOf(metric.growthPercent()));
    }
    return new KpiValue(
        BigDecimal.valueOf(metric.value()), Unit.COUNT, DataStatus.COMPLETE, change, null, null);
  }

  private static StatsTotals statsTotals(
      RepositoryDailyStats latest, List<StatsHistoryPoint> points, boolean allTime) {
    return StatsTotalsMath.statsTotals(latest, points, allTime);
  }

  private DashboardPeriod periodForStats(List<Long> repositoryIds, String periodParam) {
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    Period period = PeriodParser.parse(periodParam);
    LocalDate earliest = null;
    if (period.allTime()) {
      for (Long repositoryId : repositoryIds) {
        LocalDate repoEarliest = stats.earliestDailyStatsDate(repositoryId).orElse(null);
        if (repoEarliest != null && (earliest == null || repoEarliest.isBefore(earliest))) {
          earliest = repoEarliest;
        }
      }
      if (earliest == null) {
        earliest = today;
      }
    }
    return DashboardPeriod.of(period, today, earliest);
  }

  private record History(
      Period period, DateRange range, StatsTotals totals, List<StatsHistoryPoint> points) {}

  public record StatsHistoryResponse(
      KpiScope scope,
      String scopeId,
      Period period,
      DateRange range,
      StatsTotals totals,
      List<StatsHistoryPoint> points) {}

  public record StatsTotals(
      StatsMetricTotal stars,
      StatsMetricTotal forks,
      StatsMetricTotal watchers,
      StatsMetricTotal contributors) {}

  @JsonInclude(JsonInclude.Include.ALWAYS)
  public record StatsMetricTotal(Integer value, Integer absoluteChange, Double growthPercent) {}

  @JsonInclude(JsonInclude.Include.ALWAYS)
  public record StatsHistoryPoint(
      LocalDate date, Integer stars, Integer forks, Integer watchers, Integer contributors) {}
}
