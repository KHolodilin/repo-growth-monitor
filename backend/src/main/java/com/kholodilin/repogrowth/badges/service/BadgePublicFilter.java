package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.catalog.model.Repository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Filters repositories for public badge projections before aggregation, ranking, or totals. */
@Service
public class BadgePublicFilter {
  private final PublicationService publication;

  public BadgePublicFilter(PublicationService publication) {
    this.publication = publication;
  }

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
    if (metric == null || !metric.requiresTrafficPublication()) {
      return dashboard;
    }
    List<Repository> out = new ArrayList<>();
    for (Repository repo : dashboard) {
      if (publication.allows(repo.id(), PublicationService.Module.TRAFFIC)) {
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
}
