package com.kholodilin.repogrowth.stats.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kholodilin.repogrowth.common.api.PeriodParser;
import com.kholodilin.repogrowth.common.model.GrowthMath;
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
import com.kholodilin.repogrowth.stats.model.RepositoryDailyStats;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.repository.StatsJdbcRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

/**
 * Resource-API Stats reads. Stars/forks/watchers/contributors are tip levels at period end — not
 * summed traffic-style windows. Owner aggregates only include readable repositories. Access checks
 * belong in the controller.
 */
@Service
public class StatsReadService {

  private final StatsJdbcRepository stats;
  private final Clock clock;

  public StatsReadService(StatsJdbcRepository stats, Clock clock) {
    this.stats = stats;
    this.clock = clock;
  }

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
  public Long starsChangeSince(LocalDate fromInclusive, java.util.Set<Long> repositoryIds) {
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
    if (repositoryIds.isEmpty()) {
      StatsMetricTotal missing = new StatsMetricTotal(null, null, null);
      return new History(
          PeriodParser.parse(period.value()),
          new DateRange(period.from(), period.to()),
          new StatsTotals(missing, missing, missing, missing),
          List.of());
    }
    TreeMap<LocalDate, List<RepositoryStatDay>> byDate = new TreeMap<>();
    for (RepositoryStatDay day : stats.dailyStats(repositoryIds, period.from(), period.to())) {
      byDate.computeIfAbsent(day.date(), ignored -> new ArrayList<>()).add(day);
    }
    List<StatsHistoryPoint> points = new ArrayList<>();
    for (var entry : byDate.entrySet()) {
      List<RepositoryStatDay> rows = entry.getValue();
      boolean complete = rows.size() == repositoryIds.size();
      Integer contributors =
          complete && contributorsComplete(rows) ? uniqueContributorCount(rows) : null;
      points.add(
          new StatsHistoryPoint(
              entry.getKey(),
              complete ? sum(rows, RepositoryStatDay::stars) : null,
              complete ? sum(rows, RepositoryStatDay::forks) : null,
              complete ? sum(rows, RepositoryStatDay::watchers) : null,
              contributors));
    }
    List<RepositoryStatDay> tips = stats.latestDailyStatsOnOrBefore(repositoryIds, period.to());
    boolean complete = tips.size() == repositoryIds.size();
    int tipStars = sum(tips, RepositoryStatDay::stars);
    int tipForks = sum(tips, RepositoryStatDay::forks);
    int tipWatchers = sum(tips, RepositoryStatDay::watchers);
    Integer tipContributors = uniqueContributorCount(tips);
    boolean contributorsComplete = complete && contributorsComplete(tips);
    // Owner tip uses summed per-repo tips; publish only when every readable repo has a tip.
    StatsTotals totals =
        ownerTotals(
            complete ? tipStars : null,
            complete ? tipForks : null,
            complete ? tipWatchers : null,
            contributorsComplete ? tipContributors : null,
            tipStars,
            tipForks,
            tipWatchers,
            tipContributors == null ? 0 : tipContributors,
            points,
            period.allTime());
    Period resolved = PeriodParser.parse(period.value());
    DateRange range = new DateRange(period.from(), period.to());
    return new History(resolved, range, totals, points);
  }

  private static int sum(
      List<RepositoryStatDay> rows, java.util.function.ToIntFunction<RepositoryStatDay> metric) {
    return rows.stream().mapToInt(metric).sum();
  }

  private static boolean contributorsComplete(List<RepositoryStatDay> rows) {
    return rows.stream().allMatch(row -> row.contributorLogins() != null);
  }

  private static Integer uniqueContributorCount(List<RepositoryStatDay> rows) {
    if (rows.stream().noneMatch(row -> row.contributorLogins() != null)) {
      return null;
    }
    Set<String> normalized = new HashSet<>();
    rows.stream()
        .map(RepositoryStatDay::contributorLogins)
        .filter(java.util.Objects::nonNull)
        .flatMap(List::stream)
        .filter(login -> login != null && !login.isBlank())
        .map(login -> login.trim().toLowerCase(Locale.ROOT))
        .forEach(normalized::add);
    return normalized.size();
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
    boolean comparable = !allTime && points.size() >= 2;
    StatsHistoryPoint first = comparable ? points.getFirst() : null;
    StatsHistoryPoint last = comparable ? points.getLast() : null;
    return new StatsTotals(
        level(
            latest == null ? null : latest.stars(),
            first == null || first.stars() == null ? 0 : first.stars(),
            last == null || last.stars() == null ? 0 : last.stars(),
            comparable),
        level(
            latest == null ? null : latest.forks(),
            first == null || first.forks() == null ? 0 : first.forks(),
            last == null || last.forks() == null ? 0 : last.forks(),
            comparable),
        level(
            latest == null ? null : latest.watchers(),
            first == null || first.watchers() == null ? 0 : first.watchers(),
            last == null || last.watchers() == null ? 0 : last.watchers(),
            comparable),
        level(
            latest == null ? null : latest.contributors(),
            first == null || first.contributors() == null ? 0 : first.contributors(),
            last == null || last.contributors() == null ? 0 : last.contributors(),
            comparable));
  }

  private static StatsTotals ownerTotals(
      Integer publishedStars,
      Integer publishedForks,
      Integer publishedWatchers,
      Integer publishedContributors,
      int rawStars,
      int rawForks,
      int rawWatchers,
      int rawContributors,
      List<StatsHistoryPoint> points,
      boolean allTime) {
    boolean comparable = !allTime && points.size() >= 2;
    StatsHistoryPoint first = comparable ? points.getFirst() : null;
    StatsHistoryPoint last = comparable ? points.getLast() : null;
    return new StatsTotals(
        level(
            publishedStars,
            first == null || first.stars() == null ? 0 : first.stars(),
            last == null || last.stars() == null ? rawStars : last.stars(),
            comparable && publishedStars != null),
        level(
            publishedForks,
            first == null || first.forks() == null ? 0 : first.forks(),
            last == null || last.forks() == null ? rawForks : last.forks(),
            comparable && publishedForks != null),
        level(
            publishedWatchers,
            first == null || first.watchers() == null ? 0 : first.watchers(),
            last == null || last.watchers() == null ? rawWatchers : last.watchers(),
            comparable && publishedWatchers != null),
        level(
            publishedContributors,
            first == null || first.contributors() == null ? 0 : first.contributors(),
            last == null || last.contributors() == null ? rawContributors : last.contributors(),
            comparable && publishedContributors != null));
  }

  private static StatsMetricTotal level(
      Integer latest, int baseline, int current, boolean comparable) {
    if (!comparable) {
      return new StatsMetricTotal(latest, null, null);
    }
    return new StatsMetricTotal(latest, current - baseline, GrowthMath.percent(current, baseline));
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
