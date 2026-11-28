package com.kholodilin.repogrowth.stats.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.PeriodParser;
import com.kholodilin.repogrowth.common.model.GrowthMath;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.stats.model.RepositoryDailyStats;
import com.kholodilin.repogrowth.stats.repository.StatsJdbcRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class AdminStatsHistoryService {

  private final RepositoryService repositoryService;
  private final StatsJdbcRepository statsJdbcRepository;
  private final Clock clock;

  public AdminStatsHistoryService(
      RepositoryService repositoryService,
      StatsJdbcRepository statsJdbcRepository,
      Clock clock) {
    this.repositoryService = repositoryService;
    this.statsJdbcRepository = statsJdbcRepository;
    this.clock = clock;
  }

  public RepositoryStatsHistory statsHistory(long repositoryId, String periodParam) {
    repositoryService.get(repositoryId);
    DashboardPeriod period = periodForStats(repositoryId, periodParam);
    List<RepositoryDailyStats> history =
        statsJdbcRepository.dailyStatsHistory(
            repositoryId, period.allTime() ? null : period.from());
    List<StatsHistoryPoint> points =
        history.stream()
            .filter(day -> !day.statDate().isAfter(period.to()))
            .map(day ->
                new StatsHistoryPoint(
                    day.statDate(), day.stars(), day.forks(), day.watchers(), day.contributors()))
            .toList();
    RepositoryDailyStats tip =
        statsJdbcRepository.latestDailyStatsOnOrBefore(repositoryId, period.to()).orElse(null);
    return new RepositoryStatsHistory(
        repositoryId, period.value(), statsTotals(tip, points, period.allTime()), points);
  }

  private static StatsTotals statsTotals(
      RepositoryDailyStats latest, List<StatsHistoryPoint> points, boolean allTime) {
    boolean comparable = !allTime && points.size() >= 2;
    StatsHistoryPoint first = comparable ? points.getFirst() : null;
    StatsHistoryPoint last = comparable ? points.getLast() : null;
    return new StatsTotals(
        level(
            latest == null ? null : latest.stars(),
            first == null ? 0 : first.stars(),
            last == null ? 0 : last.stars(),
            comparable),
        level(
            latest == null ? null : latest.forks(),
            first == null ? 0 : first.forks(),
            last == null ? 0 : last.forks(),
            comparable),
        level(
            latest == null ? null : latest.watchers(),
            first == null ? 0 : first.watchers(),
            last == null ? 0 : last.watchers(),
            comparable),
        level(
            latest == null ? null : latest.contributors(),
            first == null ? 0 : first.contributors(),
            last == null ? 0 : last.contributors(),
            comparable));
  }

  private static StatsMetricTotal level(
      Integer latest, int baseline, int current, boolean comparable) {
    if (!comparable) {
      return new StatsMetricTotal(latest, null, null);
    }
    return new StatsMetricTotal(latest, current - baseline, GrowthMath.percent(current, baseline));
  }

  private DashboardPeriod periodForStats(long repositoryId, String periodParam) {
    LocalDate today = LocalDate.now(clock);
    Period period = PeriodParser.parse(periodParam);
    LocalDate earliest = null;
    if (period.allTime()) {
      earliest = statsJdbcRepository.earliestDailyStatsDate(repositoryId).orElse(today);
    }
    return DashboardPeriod.of(period, today, earliest);
  }


  public record RepositoryStatsHistory(
      long repositoryId, String period, StatsTotals totals, List<StatsHistoryPoint> points) {}

  public record StatsTotals(
      StatsMetricTotal stars,
      StatsMetricTotal forks,
      StatsMetricTotal watchers,
      StatsMetricTotal contributors) {}

  @JsonInclude(JsonInclude.Include.ALWAYS)
  public record StatsMetricTotal(Integer value, Integer absoluteChange, Double growthPercent) {}

  public record StatsHistoryPoint(
      LocalDate date, int stars, int forks, int watchers, int contributors) {}
}
