package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.PortfolioStats;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.StatsPoint;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.TrafficLeader;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.TrafficPoint;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

/** Facade for portfolio traffic/stats series math. */
public final class PortfolioSeriesMath {

  private PortfolioSeriesMath() {}

  public static List<TrafficPoint> portfolioSeries(
      LocalDate from,
      LocalDate to,
      LocalDate today,
      int tracked,
      Map<LocalDate, List<RepositoryDayTotals>> byDate) {
    return PortfolioTrafficSeriesMath.portfolioSeries(from, to, today, tracked, byDate);
  }

  public static List<StatsPoint> portfolioStatsSeries(
      LocalDate from,
      LocalDate to,
      LocalDate today,
      int tracked,
      Map<LocalDate, List<RepositoryStatDay>> byDate) {
    return PortfolioStatsSeriesMath.portfolioStatsSeries(from, to, today, tracked, byDate);
  }

  public static PortfolioStats portfolioStats(
      List<RepositoryStatDay> latest, boolean allTime, List<StatsPoint> points) {
    return PortfolioStatsSeriesMath.portfolioStats(latest, allTime, points);
  }

  public static PortfolioStats portfolioStats(
      List<RepositoryStatDay> latest, boolean allTime, int tracked, List<StatsPoint> points) {
    return PortfolioStatsSeriesMath.portfolioStats(latest, allTime, tracked, points);
  }

  public static boolean contributorsComplete(List<RepositoryStatDay> latest, int tracked) {
    return PortfolioStatsSeriesMath.contributorsComplete(latest, tracked);
  }

  public static Integer uniqueContributorCount(List<RepositoryStatDay> rows) {
    return PortfolioStatsSeriesMath.uniqueContributorCount(rows);
  }

  public static List<TrafficLeader> topUniqueContributorShares(List<RepositoryStatDay> rows) {
    return PortfolioStatsSeriesMath.topUniqueContributorShares(rows);
  }

  public static List<TrafficLeader> topShares(
      List<RepositoryDayTotals> rows, ToLongFunction<RepositoryDayTotals> metric) {
    return PortfolioTrafficSeriesMath.topShares(rows, metric);
  }

  public static List<TrafficLeader> topStatShares(
      List<RepositoryStatDay> rows, ToIntFunction<RepositoryStatDay> metric) {
    return PortfolioStatsSeriesMath.topStatShares(rows, metric);
  }

  public static <T> List<T> dropTrailingGaps(List<T> points, Function<T, Long> views) {
    return PortfolioStatsSeriesMath.dropTrailingGaps(points, views);
  }
}
