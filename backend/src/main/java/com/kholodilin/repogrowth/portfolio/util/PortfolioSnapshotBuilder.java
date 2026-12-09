package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService.PortfolioSnapshot;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService.RepositoryMetrics;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds the compact portfolio snapshot used by older clients. */
public final class PortfolioSnapshotBuilder {

  private PortfolioSnapshotBuilder() {}

  public static PortfolioSnapshot build(
      LocalDate from,
      List<Repository> tracked,
      List<Repository> trafficTracked,
      List<Repository> statsTracked,
      TrafficReadService trafficReads) {
    Set<Long> trafficIds =
        trafficTracked.stream().map(Repository::id).collect(Collectors.toUnmodifiableSet());
    Set<Long> statsIds =
        statsTracked.stream().map(Repository::id).collect(Collectors.toUnmodifiableSet());
    Long stars =
        statsTracked.isEmpty() ? null : statsTracked.stream().mapToLong(Repository::stars).sum();
    List<RepositoryMetrics> rows =
        tracked.stream()
            .map(repository -> metricsFor(repository, from, trafficIds, statsIds, trafficReads))
            .toList();
    return new PortfolioSnapshot(
        tracked.size(),
        sumMetric(trafficTracked, rows, RepositoryMetrics::views),
        sumMetric(trafficTracked, rows, RepositoryMetrics::visitors),
        sumMetric(trafficTracked, rows, RepositoryMetrics::clones),
        uniqueCloners(from, trafficTracked, trafficReads),
        stars,
        rows);
  }

  private static RepositoryMetrics metricsFor(
      Repository repository,
      LocalDate from,
      Set<Long> trafficIds,
      Set<Long> statsIds,
      TrafficReadService trafficReads) {
    TrafficTotals repoTotals =
        trafficIds.contains(repository.id()) ? trafficReads.totals(repository.id(), from) : null;
    return new RepositoryMetrics(
        repository.id(),
        repository.fullName(),
        repoTotals == null ? null : repoTotals.uniqueVisitors(),
        repoTotals == null ? null : repoTotals.views(),
        repoTotals == null ? null : repoTotals.clones(),
        statsIds.contains(repository.id()) ? repository.stars() : null);
  }

  private static Long sumMetric(
      List<Repository> trafficTracked,
      List<RepositoryMetrics> rows,
      Function<RepositoryMetrics, Long> metric) {
    if (trafficTracked.isEmpty()) {
      return null;
    }
    return rows.stream()
        .map(metric)
        .filter(value -> value != null)
        .mapToLong(Long::longValue)
        .sum();
  }

  private static Long uniqueCloners(
      LocalDate from, List<Repository> trafficTracked, TrafficReadService trafficReads) {
    if (trafficTracked.isEmpty()) {
      return null;
    }
    return trafficTracked.stream()
        .mapToLong(repository -> trafficReads.totals(repository.id(), from).uniqueCloners())
        .sum();
  }
}
