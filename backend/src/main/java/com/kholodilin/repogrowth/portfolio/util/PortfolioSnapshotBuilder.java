package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService.PortfolioSnapshot;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService.RepositoryMetrics;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds the compact portfolio snapshot used by older clients. */
public final class PortfolioSnapshotBuilder {

  private static final TrafficTotals NO_TRAFFIC = new TrafficTotals(0, 0, 0, 0);

  private PortfolioSnapshotBuilder() {}

  public static PortfolioSnapshot build(
      List<Repository> tracked,
      List<Repository> trafficTracked,
      List<Repository> statsTracked,
      Map<Long, TrafficTotals> totalsByRepository) {
    Set<Long> trafficIds =
        trafficTracked.stream().map(Repository::id).collect(Collectors.toUnmodifiableSet());
    Set<Long> statsIds =
        statsTracked.stream().map(Repository::id).collect(Collectors.toUnmodifiableSet());
    Long stars =
        statsTracked.isEmpty() ? null : statsTracked.stream().mapToLong(Repository::stars).sum();
    List<RepositoryMetrics> rows =
        tracked.stream()
            .map(repository -> metricsFor(repository, trafficIds, statsIds, totalsByRepository))
            .toList();
    return new PortfolioSnapshot(
        tracked.size(),
        sumMetric(trafficTracked, rows, RepositoryMetrics::views),
        sumMetric(trafficTracked, rows, RepositoryMetrics::visitors),
        sumMetric(trafficTracked, rows, RepositoryMetrics::clones),
        uniqueCloners(trafficTracked, totalsByRepository),
        stars,
        rows);
  }

  private static RepositoryMetrics metricsFor(
      Repository repository,
      Set<Long> trafficIds,
      Set<Long> statsIds,
      Map<Long, TrafficTotals> totalsByRepository) {
    TrafficTotals repoTotals =
        trafficIds.contains(repository.id())
            ? totalsByRepository.getOrDefault(repository.id(), NO_TRAFFIC)
            : null;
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
      List<Repository> trafficTracked, Map<Long, TrafficTotals> totalsByRepository) {
    if (trafficTracked.isEmpty()) {
      return null;
    }
    return trafficTracked.stream()
        .mapToLong(repository ->
            totalsByRepository.getOrDefault(repository.id(), NO_TRAFFIC).uniqueCloners())
        .sum();
  }
}
