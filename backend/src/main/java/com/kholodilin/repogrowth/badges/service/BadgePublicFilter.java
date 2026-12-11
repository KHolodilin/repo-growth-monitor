package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.catalog.model.Repository;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Filters repositories for public badge projections before aggregation, ranking, or totals. */
@RequiredArgsConstructor
@Service
public class BadgePublicFilter {
  private final PublicationService publication;

  public List<Repository> filterDashboard(List<Repository> repositories) {
    List<Repository> out = new ArrayList<>();
    for (Repository repo : repositories) {
      if (publication.allows(repo.id(), PublicationService.Module.DASHBOARD)) {
        out.add(repo);
      }
    }
    return out;
  }

  public List<Repository> filterForMetric(List<Repository> repositories, BadgeMetric metric) {
    List<Repository> dashboard = filterDashboard(repositories);
    PublicationService.Module module = module(metric);
    if (module == null || module == PublicationService.Module.DASHBOARD) {
      return dashboard;
    }
    List<Repository> out = new ArrayList<>();
    for (Repository repo : dashboard) {
      if (publication.allows(repo.id(), module)) {
        out.add(repo);
      }
    }
    return out;
  }

  /** Repositories whose Dashboard and Stats modules are both published. */
  public List<Repository> filterDashboardAndStats(List<Repository> repositories) {
    List<Repository> out = new ArrayList<>();
    for (Repository repo : filterDashboard(repositories)) {
      if (publication.allows(repo.id(), PublicationService.Module.STATS)) {
        out.add(repo);
      }
    }
    return out;
  }

  public List<Long> ids(List<Repository> repositories) {
    return repositories.stream().map(Repository::id).toList();
  }

  public boolean allowsDashboard(long repositoryId) {
    return publication.allows(repositoryId, PublicationService.Module.DASHBOARD);
  }

  public boolean allowsTraffic(long repositoryId) {
    return publication.allows(repositoryId, PublicationService.Module.TRAFFIC);
  }

  public boolean allowsStats(long repositoryId) {
    return publication.allows(repositoryId, PublicationService.Module.STATS);
  }

  private static PublicationService.Module module(BadgeMetric metric) {
    if (metric == null
        || metric == BadgeMetric.REPOSITORIES
        || metric == BadgeMetric.PROFILE_VIEWS) {
      return PublicationService.Module.DASHBOARD;
    }
    if (metric.requiresStatsPublication()) {
      return PublicationService.Module.STATS;
    }
    if (metric.requiresTrafficPublication()) {
      return PublicationService.Module.TRAFFIC;
    }
    return null;
  }
}
