package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.TrafficLeader;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.TrafficPoint;
import com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToLongFunction;

/** Traffic series math for portfolio charts. */
final class PortfolioTrafficSeriesMath {

  private PortfolioTrafficSeriesMath() {}

  static List<TrafficPoint> portfolioSeries(
      LocalDate from,
      LocalDate to,
      LocalDate today,
      int tracked,
      Map<LocalDate, List<RepositoryDayTotals>> byDate) {
    LocalDate expectedEnd = to.isBefore(today.minusDays(1)) ? to : today.minusDays(1);
    LocalDate first = firstObserved(from, expectedEnd, byDate);
    if (first == null) {
      return List.of();
    }
    LocalDate last = lastObserved(from, expectedEnd, byDate);
    List<TrafficPoint> points = new ArrayList<>();
    for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
      points.add(trafficPointForDay(day, tracked, byDate));
    }
    return points;
  }

  private static LocalDate firstObserved(
      LocalDate from, LocalDate expectedEnd, Map<LocalDate, List<RepositoryDayTotals>> byDate) {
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

  private static LocalDate lastObserved(
      LocalDate from, LocalDate expectedEnd, Map<LocalDate, List<RepositoryDayTotals>> byDate) {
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

  private static TrafficPoint trafficPointForDay(
      LocalDate day, int tracked, Map<LocalDate, List<RepositoryDayTotals>> byDate) {
    List<RepositoryDayTotals> rows = byDate.getOrDefault(day, List.of());
    if (rows.isEmpty()) {
      return new TrafficPoint(
          day, null, null, null, null, List.of(), List.of(), List.of(), tracked);
    }
    long views = 0;
    long visitors = 0;
    long clones = 0;
    long uniqueCloners = 0;
    Set<String> names = new HashSet<>();
    for (RepositoryDayTotals row : rows) {
      views += row.views();
      visitors += row.uniqueVisitors();
      clones += row.clones();
      uniqueCloners += row.uniqueCloners();
      names.add(row.fullName());
    }
    return new TrafficPoint(
        day,
        views,
        visitors,
        clones,
        uniqueCloners,
        topShares(rows, RepositoryDayTotals::views),
        topShares(rows, RepositoryDayTotals::uniqueVisitors),
        topShares(rows, RepositoryDayTotals::clones),
        Math.max(0, tracked - names.size()));
  }

  static List<TrafficLeader> topShares(
      List<RepositoryDayTotals> rows, ToLongFunction<RepositoryDayTotals> metric) {
    List<TrafficLeader> shares = new ArrayList<>();
    for (RepositoryDayTotals row : rows) {
      long value = metric.applyAsLong(row);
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
}
