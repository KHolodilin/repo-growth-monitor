package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class BadgeMetricsSnapshotService {
  private final RepositoryService repositories;
  private final BadgePublicFilter publicFilter;
  private final BadgeOwnerMetricsFiller ownerMetrics;
  private final BadgeRepositoryMetricsFiller repositoryMetrics;
  private final PortfolioSeriesBuilder portfolioSeries;
  private final TopRepositoriesAssembler topRepositories;

  public BadgeMetricsSnapshotService(
      RepositoryService repositories,
      StatsReadService stats,
      TrafficReadService traffic,
      BadgePublicFilter publicFilter,
      Clock clock) {
    this.repositories = repositories;
    this.publicFilter = publicFilter;
    this.ownerMetrics = new BadgeOwnerMetricsFiller(stats, traffic, publicFilter);
    this.repositoryMetrics = new BadgeRepositoryMetricsFiller(stats, traffic, publicFilter);
    this.portfolioSeries = new PortfolioSeriesBuilder(stats, traffic, publicFilter, clock);
    this.topRepositories = new TopRepositoriesAssembler(stats, traffic, publicFilter, clock);
  }

  public BadgeMetricsSnapshot build(
      BadgeType type,
      BadgeConfig config,
      BadgeTheme theme,
      Period period,
      long ownerId,
      Long repositoryId,
      long profileViews,
      boolean publicProjection) {
    Scope scope = resolveScope(ownerId, repositoryId, publicProjection);
    SnapshotBuffers buffers = new SnapshotBuffers();
    fillForConfig(
        config, period, ownerId, repositoryId, profileViews, publicProjection, scope, buffers);
    return buffers.toSnapshot(
        type,
        theme,
        period,
        scope.ownerLogin(),
        scope.repoName(),
        config,
        profileViews,
        publicProjection);
  }

  private Scope resolveScope(long ownerId, Long repositoryId, boolean publicProjection) {
    GitHubOwner owner = repositories.owner(ownerId);
    List<Repository> ownerRepos =
        repositories.list(false).stream().filter(r -> r.ownerId() == ownerId).toList();
    List<Repository> scoped =
        publicProjection ? publicFilter.filterDashboard(ownerRepos) : ownerRepos;
    String repoName = null;
    if (repositoryId != null) {
      Repository repo = repositories.get(repositoryId);
      repoName = repo.name();
      if (publicProjection && !publicFilter.allowsDashboard(repositoryId)) {
        scoped = List.of();
      }
    }
    return new Scope(owner.login(), repoName, ownerRepos, scoped);
  }

  private void fillForConfig(
      BadgeConfig config,
      Period period,
      long ownerId,
      Long repositoryId,
      long profileViews,
      boolean publicProjection,
      Scope scope,
      SnapshotBuffers buffers) {
    String periodWire = BadgePeriods.wire(period);
    switch (config) {
      case ProfileBadgeConfig c ->
          fillProfile(c, ownerId, periodWire, profileViews, publicProjection, scope, buffers);
      case RepositoryBadgeConfig c ->
          fillRepository(c, repositoryId, periodWire, publicProjection, buffers);
      case PortfolioGrowthConfig c -> fillPortfolio(c, period, publicProjection, scope, buffers);
      case TopRepositoriesConfig c -> fillTop(c, period, publicProjection, scope, buffers);
      case ViewCounterConfig ignored ->
          buffers.metrics.put(
              BadgeMetric.PROFILE_VIEWS, BadgeMetricsSnapshot.MetricValue.of(profileViews, null));
    }
  }

  private void fillProfile(
      ProfileBadgeConfig config,
      long ownerId,
      String periodWire,
      long profileViews,
      boolean publicProjection,
      Scope scope,
      SnapshotBuffers buffers) {
    ownerMetrics.fill(
        buffers.metrics,
        buffers.sparklines,
        config.metrics(),
        ownerId,
        scope.scoped(),
        periodWire,
        config,
        publicProjection);
    if (config.includeProfileViews()) {
      buffers.metrics.put(
          BadgeMetric.PROFILE_VIEWS, BadgeMetricsSnapshot.MetricValue.of(profileViews, null));
    }
  }

  private void fillRepository(
      RepositoryBadgeConfig config,
      Long repositoryId,
      String periodWire,
      boolean publicProjection,
      SnapshotBuffers buffers) {
    if (repositoryId == null) {
      return;
    }
    boolean allow = !publicProjection || publicFilter.allowsDashboard(repositoryId);
    if (!allow) {
      return;
    }
    repositoryMetrics.fill(
        buffers.metrics,
        buffers.sparklines,
        config.metrics(),
        repositoryId,
        periodWire,
        config.showMiniCharts(),
        publicProjection);
  }

  private void fillPortfolio(
      PortfolioGrowthConfig config,
      Period period,
      boolean publicProjection,
      Scope scope,
      SnapshotBuffers buffers) {
    List<Repository> metricScoped =
        publicProjection
            ? publicFilter.filterForMetric(scope.scoped(), config.metric())
            : scope.scoped();
    PortfolioSeriesBuilder.PortfolioSeries series =
        portfolioSeries.build(metricScoped, period, config.mode(), config.metric());
    buffers.portfolioPoints = series.points();
    buffers.portfolioTotal = series.total();
    buffers.portfolioGained = series.gained();
  }

  private void fillTop(
      TopRepositoriesConfig config,
      Period period,
      boolean publicProjection,
      Scope scope,
      SnapshotBuffers buffers) {
    List<Repository> candidates =
        publicProjection ? publicFilter.filterDashboard(scope.ownerRepos()) : scope.ownerRepos();
    buffers.topScopeCount = candidates.size();
    buffers.top = topRepositories.assemble(candidates, config, period, publicProjection);
  }

  private record Scope(
      String ownerLogin, String repoName, List<Repository> ownerRepos, List<Repository> scoped) {}

  private static final class SnapshotBuffers {
    final Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics =
        new EnumMap<>(BadgeMetric.class);
    final Map<BadgeMetric, List<ChartPoint>> sparklines = new EnumMap<>(BadgeMetric.class);
    List<ChartPoint> portfolioPoints = List.of();
    Long portfolioTotal;
    Long portfolioGained;
    List<TopRepoItem> top = List.of();
    int topScopeCount;

    BadgeMetricsSnapshot toSnapshot(
        BadgeType type,
        BadgeTheme theme,
        Period period,
        String ownerLogin,
        String repoName,
        BadgeConfig config,
        long profileViews,
        boolean publicProjection) {
      return new BadgeMetricsSnapshot(
          type,
          theme,
          period,
          ownerLogin,
          repoName,
          config,
          metrics,
          sparklines,
          portfolioPoints,
          portfolioTotal,
          portfolioGained,
          top,
          topScopeCount,
          profileViews,
          publicProjection);
    }
  }
}
