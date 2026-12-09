package com.kholodilin.repogrowth.stats.util;

import com.kholodilin.repogrowth.common.util.PeriodParser;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.common.model.period.DateRange;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.stats.repository.StatsJdbcRepository;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryPoint;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsMetricTotal;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsTotals;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToIntFunction;
import com.kholodilin.repogrowth.stats.service.StatsTotalsMath;

/** Builds owner-scoped stats history aggregates. */
public final class OwnerStatsHistoryBuilder {

  private OwnerStatsHistoryBuilder() {}

  public record History(
      Period period, DateRange range, StatsTotals totals, List<StatsHistoryPoint> points) {}

  public static History build(
      List<Long> repositoryIds, DashboardPeriod period, StatsJdbcRepository stats) {
    if (repositoryIds.isEmpty()) {
      StatsMetricTotal missing = new StatsMetricTotal(null, null, null);
      return new History(
          PeriodParser.parse(period.value()),
          new DateRange(period.from(), period.to()),
          new StatsTotals(missing, missing, missing, missing),
          List.of());
    }
    List<StatsHistoryPoint> points = points(repositoryIds, period, stats);
    List<RepositoryStatDay> tips = stats.latestDailyStatsOnOrBefore(repositoryIds, period.to());
    boolean complete = tips.size() == repositoryIds.size();
    int tipStars = sum(tips, RepositoryStatDay::stars);
    int tipForks = sum(tips, RepositoryStatDay::forks);
    int tipWatchers = sum(tips, RepositoryStatDay::watchers);
    Integer tipContributors = uniqueContributorCount(tips);
    boolean contributorsCompleteFlag = complete && contributorsComplete(tips);
    StatsTotals totals =
        StatsTotalsMath.ownerTotals(
            complete ? tipStars : null,
            complete ? tipForks : null,
            complete ? tipWatchers : null,
            contributorsCompleteFlag ? tipContributors : null,
            tipStars,
            tipForks,
            tipWatchers,
            tipContributors == null ? 0 : tipContributors,
            points,
            period.allTime());
    return new History(
        PeriodParser.parse(period.value()),
        new DateRange(period.from(), period.to()),
        totals,
        points);
  }

  private static List<StatsHistoryPoint> points(
      List<Long> repositoryIds, DashboardPeriod period, StatsJdbcRepository stats) {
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
    return points;
  }

  private static int sum(List<RepositoryStatDay> rows, ToIntFunction<RepositoryStatDay> metric) {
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
}
