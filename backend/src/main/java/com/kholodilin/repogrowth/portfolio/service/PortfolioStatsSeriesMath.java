package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.common.model.GrowthMath;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PortfolioStats;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.StatsPoint;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.StatsTotal;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.TrafficLeader;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Stats series and tip totals for portfolio charts. */
final class PortfolioStatsSeriesMath {

  private PortfolioStatsSeriesMath() {}

  static List<StatsPoint> portfolioStatsSeries(
      LocalDate from,
      LocalDate to,
      LocalDate today,
      int tracked,
      Map<LocalDate, List<RepositoryStatDay>> byDate) {
    LocalDate expectedEnd = to.isBefore(today.minusDays(1)) ? to : today.minusDays(1);
    LocalDate first = firstStatDay(from, expectedEnd, byDate);
    if (first == null) {
      return List.of();
    }
    LocalDate last = lastStatDay(from, expectedEnd, byDate);
    List<StatsPoint> points = new ArrayList<>();
    for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
      points.add(statsPointForDay(day, tracked, byDate));
    }
    return points;
  }

  private static LocalDate firstStatDay(
      LocalDate from, LocalDate expectedEnd, Map<LocalDate, List<RepositoryStatDay>> byDate) {
    LocalDate first = null;
    for (var entry : byDate.entrySet()) {
      LocalDate day = entry.getKey();
      if (day.isBefore(from) || day.isAfter(expectedEnd) || entry.getValue().isEmpty()) {
        continue;
      }
      if (first == null || day.isBefore(first)) {
        first = day;
      }
    }
    return first;
  }

  private static LocalDate lastStatDay(
      LocalDate from, LocalDate expectedEnd, Map<LocalDate, List<RepositoryStatDay>> byDate) {
    LocalDate last = null;
    for (var entry : byDate.entrySet()) {
      LocalDate day = entry.getKey();
      if (day.isBefore(from) || day.isAfter(expectedEnd) || entry.getValue().isEmpty()) {
        continue;
      }
      if (last == null || day.isAfter(last)) {
        last = day;
      }
    }
    return last;
  }

  private static StatsPoint statsPointForDay(
      LocalDate day, int tracked, Map<LocalDate, List<RepositoryStatDay>> byDate) {
    List<RepositoryStatDay> rows = byDate.getOrDefault(day, List.of());
    if (rows.isEmpty()) {
      return new StatsPoint(day, null, null, null, null, tracked);
    }
    int stars = 0;
    int forks = 0;
    int watchers = 0;
    Set<Long> ids = new HashSet<>();
    for (RepositoryStatDay row : rows) {
      stars += row.stars();
      forks += row.forks();
      watchers += row.watchers();
      ids.add(row.repositoryId());
    }
    return new StatsPoint(
        day,
        stars,
        forks,
        watchers,
        uniqueContributorCount(rows),
        topStatShares(rows, RepositoryStatDay::stars),
        topStatShares(rows, RepositoryStatDay::forks),
        topStatShares(rows, RepositoryStatDay::watchers),
        topUniqueContributorShares(rows),
        Math.max(0, tracked - ids.size()));
  }

  static PortfolioStats portfolioStats(
      List<RepositoryStatDay> latest, boolean allTime, List<StatsPoint> points) {
    return portfolioStats(latest, allTime, latest.size(), points);
  }

  static PortfolioStats portfolioStats(
      List<RepositoryStatDay> latest, boolean allTime, int tracked, List<StatsPoint> points) {
    List<StatsPoint> present = points.stream().filter(point -> point.stars() != null).toList();
    List<StatsPoint> uniquePresent =
        points.stream().filter(point -> point.contributors() != null).toList();
    boolean comparable = !allTime && present.size() >= 2;
    boolean uniqueComparable = !allTime && uniquePresent.size() >= 2;
    StatsPoint first = comparable ? present.getFirst() : null;
    StatsPoint last = comparable ? present.getLast() : null;
    StatsPoint uniqueFirst = uniqueComparable ? uniquePresent.getFirst() : null;
    StatsPoint uniqueLast = uniqueComparable ? uniquePresent.getLast() : null;
    Integer unique = uniqueContributorCount(latest);
    boolean uniqueComplete = unique != null && contributorsComplete(latest, tracked);
    return new PortfolioStats(
        new DashboardResponse.StatsTotals(
            levelStars(latest, comparable, first, last),
            levelForks(latest, comparable, first, last),
            levelWatchers(latest, comparable, first, last),
            levelContributors(unique, uniqueComparable, uniqueFirst, uniqueLast, uniqueComplete)),
        points);
  }

  private static StatsTotal levelStars(
      List<RepositoryStatDay> latest, boolean comparable, StatsPoint first, StatsPoint last) {
    return portfolioLevel(
        sum(latest, RepositoryStatDay::stars),
        comparable,
        pointValue(first == null ? null : first.stars()),
        pointValue(last == null ? null : last.stars()));
  }

  private static StatsTotal levelForks(
      List<RepositoryStatDay> latest, boolean comparable, StatsPoint first, StatsPoint last) {
    return portfolioLevel(
        sum(latest, RepositoryStatDay::forks),
        comparable,
        pointValue(first == null ? null : first.forks()),
        pointValue(last == null ? null : last.forks()));
  }

  private static StatsTotal levelWatchers(
      List<RepositoryStatDay> latest, boolean comparable, StatsPoint first, StatsPoint last) {
    return portfolioLevel(
        sum(latest, RepositoryStatDay::watchers),
        comparable,
        pointValue(first == null ? null : first.watchers()),
        pointValue(last == null ? null : last.watchers()));
  }

  private static StatsTotal levelContributors(
      Integer unique,
      boolean uniqueComparable,
      StatsPoint uniqueFirst,
      StatsPoint uniqueLast,
      boolean uniqueComplete) {
    return portfolioLevel(
        unique,
        uniqueComparable,
        pointValue(uniqueFirst == null ? null : uniqueFirst.contributors()),
        pointValue(uniqueLast == null ? null : uniqueLast.contributors()),
        unique == null ? null : uniqueComplete);
  }

  static boolean contributorsComplete(List<RepositoryStatDay> latest, int tracked) {
    if (latest.size() < tracked) {
      return false;
    }
    for (RepositoryStatDay row : latest) {
      if (row.contributorLogins() == null) {
        return false;
      }
      if (row.contributors() != row.contributorLogins().size()) {
        return false;
      }
    }
    return true;
  }

  static Integer uniqueContributorCount(List<RepositoryStatDay> rows) {
    boolean anyCollected = false;
    Set<String> logins = new HashSet<>();
    for (RepositoryStatDay row : rows) {
      if (row.contributorLogins() == null) {
        continue;
      }
      anyCollected = true;
      row.contributorLogins().stream()
          .filter(login -> login != null && !login.isBlank())
          .map(login -> login.trim().toLowerCase(Locale.ROOT))
          .forEach(logins::add);
    }
    return anyCollected ? logins.size() : null;
  }

  static List<TrafficLeader> topUniqueContributorShares(List<RepositoryStatDay> rows) {
    List<RepositoryStatDay> withLogins =
        rows.stream().filter(row -> row.contributorLogins() != null).toList();
    if (withLogins.isEmpty()) {
      return List.of();
    }
    return topStatShares(withLogins, row -> row.contributorLogins().size());
  }

  private static Integer sum(
      List<RepositoryStatDay> rows, ToIntFunction<RepositoryStatDay> metric) {
    if (rows.isEmpty()) {
      return null;
    }
    int total = 0;
    for (RepositoryStatDay row : rows) {
      total += metric.applyAsInt(row);
    }
    return total;
  }

  private static int pointValue(Integer value) {
    return value == null ? 0 : value;
  }

  private static StatsTotal portfolioLevel(
      Integer latest, boolean comparable, int baseline, int current) {
    return portfolioLevel(latest, comparable, baseline, current, null);
  }

  private static StatsTotal portfolioLevel(
      Integer latest, boolean comparable, int baseline, int current, Boolean complete) {
    if (!comparable) {
      return new StatsTotal(latest, null, null, complete);
    }
    return new StatsTotal(
        latest, current - baseline, GrowthMath.percent(current, baseline), complete);
  }

  static List<TrafficLeader> topStatShares(
      List<RepositoryStatDay> rows, ToIntFunction<RepositoryStatDay> metric) {
    List<TrafficLeader> shares = new ArrayList<>();
    for (RepositoryStatDay row : rows) {
      long value = metric.applyAsInt(row);
      if (value <= 0) {
        continue;
      }
      shares.add(new TrafficLeader(row.fullName(), value));
    }
    return rankLeaders(shares);
  }

  private static List<TrafficLeader> rankLeaders(List<TrafficLeader> shares) {
    shares.sort(
        Comparator.comparingLong(TrafficLeader::value)
            .reversed()
            .thenComparing(TrafficLeader::fullName));
    return List.copyOf(shares.subList(0, Math.min(3, shares.size())));
  }

  static <T> List<T> dropTrailingGaps(List<T> points, Function<T, Long> views) {
    int end = points.size();
    while (end > 0 && views.apply(points.get(end - 1)) == null) {
      end--;
    }
    return end == points.size() ? points : new ArrayList<>(points.subList(0, end));
  }
}
