package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PortfolioStats;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.StatsPoint;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.TrafficLeader;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.TrafficPoint;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

/** Facade for portfolio traffic/stats series math. */
final class PortfolioSeriesMath {

  private PortfolioSeriesMath() {}

  static List<TrafficPoint> portfolioSeries(
      LocalDate from,
      LocalDate to,
      LocalDate today,
      int tracked,
      Map<LocalDate, List<RepositoryDayTotals>> byDate) {
    return PortfolioTrafficSeriesMath.portfolioSeries(from, to, today, tracked, byDate);
  }

  static List<StatsPoint> portfolioStatsSeries(
      LocalDate from,
      LocalDate to,
      LocalDate today,
      int tracked,
      Map<LocalDate, List<RepositoryStatDay>> byDate) {
    return PortfolioStatsSeriesMath.portfolioStatsSeries(from, to, today, tracked, byDate);
  }

  static PortfolioStats portfolioStats(
      List<RepositoryStatDay> latest, boolean allTime, List<StatsPoint> points) {
    return PortfolioStatsSeriesMath.portfolioStats(latest, allTime, points);
  }

  static PortfolioStats portfolioStats(
      List<RepositoryStatDay> latest, boolean allTime, int tracked, List<StatsPoint> points) {
    return PortfolioStatsSeriesMath.portfolioStats(latest, allTime, tracked, points);
  }

  static boolean contributorsComplete(List<RepositoryStatDay> latest, int tracked) {
    return PortfolioStatsSeriesMath.contributorsComplete(latest, tracked);
  }

  static Integer uniqueContributorCount(List<RepositoryStatDay> rows) {
    return PortfolioStatsSeriesMath.uniqueContributorCount(rows);
  }

  static List<TrafficLeader> topUniqueContributorShares(List<RepositoryStatDay> rows) {
    return PortfolioStatsSeriesMath.topUniqueContributorShares(rows);
  }

  static List<TrafficLeader> topShares(
      List<RepositoryDayTotals> rows, ToLongFunction<RepositoryDayTotals> metric) {
    return PortfolioTrafficSeriesMath.topShares(rows, metric);
  }

  static List<TrafficLeader> topStatShares(
      List<RepositoryStatDay> rows, ToIntFunction<RepositoryStatDay> metric) {
    return PortfolioStatsSeriesMath.topStatShares(rows, metric);
  }

  static <T> List<T> dropTrailingGaps(List<T> points, Function<T, Long> views) {
    return PortfolioStatsSeriesMath.dropTrailingGaps(points, views);
  }
}
