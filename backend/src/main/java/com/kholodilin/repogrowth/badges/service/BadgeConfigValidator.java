package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.badges.model.BadgeFormat;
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
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class BadgeConfigValidator {
  /** Preferred 3/5/10; legacy 4/6 remain valid until the user changes them. */
  private static final Set<Integer> TOP_COUNTS = Set.of(3, 4, 5, 6, 10);

  private static final Set<BadgeMetric> TOP_RANK =
      EnumSet.of(
          BadgeMetric.STARS,
          BadgeMetric.FORKS,
          BadgeMetric.WATCHERS,
          BadgeMetric.UNIQUE_CONTRIBUTORS,
          BadgeMetric.VIEWS,
          BadgeMetric.VISITORS,
          BadgeMetric.CLONES,
          BadgeMetric.UNIQUE_CLONERS,
          BadgeMetric.STARS_GAINED);
  private static final Set<BadgeMetric> PROFILE_ALLOWED =
      EnumSet.of(
          BadgeMetric.STARS,
          BadgeMetric.FORKS,
          BadgeMetric.WATCHERS,
          BadgeMetric.UNIQUE_CONTRIBUTORS,
          BadgeMetric.VIEWS,
          BadgeMetric.VISITORS,
          BadgeMetric.CLONES,
          BadgeMetric.UNIQUE_CLONERS,
          BadgeMetric.REPOSITORIES,
          BadgeMetric.PROFILE_VIEWS);
  private static final Set<BadgeMetric> REPOSITORY_ALLOWED =
      EnumSet.of(
          BadgeMetric.STARS,
          BadgeMetric.FORKS,
          BadgeMetric.WATCHERS,
          BadgeMetric.UNIQUE_CONTRIBUTORS,
          BadgeMetric.VIEWS,
          BadgeMetric.VISITORS,
          BadgeMetric.CLONES,
          BadgeMetric.UNIQUE_CLONERS);

  /** Portfolio growth single-select: Stats + Traffic + Profile extras. */
  private static final Set<BadgeMetric> PORTFOLIO_ALLOWED =
      EnumSet.of(
          BadgeMetric.STARS,
          BadgeMetric.FORKS,
          BadgeMetric.WATCHERS,
          BadgeMetric.UNIQUE_CONTRIBUTORS,
          BadgeMetric.VIEWS,
          BadgeMetric.VISITORS,
          BadgeMetric.CLONES,
          BadgeMetric.UNIQUE_CLONERS,
          BadgeMetric.PROFILE_VIEWS,
          BadgeMetric.REPOSITORIES);

  private final RepositoryService repositories;
  private final PublicationService publication;
  private final BadgePublicationDependencyResolver dependencies;

  public BadgeConfigValidator(
      RepositoryService repositories,
      PublicationService publication,
      BadgePublicationDependencyResolver dependencies) {
    this.repositories = repositories;
    this.publication = publication;
    this.dependencies = dependencies;
  }

  public Period requirePeriod(String raw) {
    try {
      return BadgePeriods.parse(raw);
    } catch (IllegalArgumentException ex) {
      throw ApiException.validation(ex.getMessage());
    }
  }

  public BadgeTheme requireTheme(String raw) {
    try {
      return BadgeTheme.parse(raw);
    } catch (IllegalArgumentException ex) {
      throw ApiException.validation(ex.getMessage());
    }
  }

  public BadgeType requireType(String raw) {
    try {
      return BadgeType.parse(raw);
    } catch (IllegalArgumentException ex) {
      throw ApiException.validation(ex.getMessage());
    }
  }

  public void validate(
      BadgeType type, BadgeConfig config, long ownerId, Long repositoryId, Period period) {
    if (config == null || config.type() != type) {
      throw ApiException.validation("Config type must match badge type");
    }
    requirePeriod(BadgePeriods.wire(period));
    repositories.owner(ownerId);
    switch (config) {
      case ProfileBadgeConfig c -> validateProfile(c, repositoryId);
      case RepositoryBadgeConfig c -> validateRepository(c, ownerId, repositoryId);
      case PortfolioGrowthConfig c -> validatePortfolio(c, repositoryId);
      case TopRepositoriesConfig c -> validateTop(c, ownerId, repositoryId);
      case ViewCounterConfig c -> validateViewCounter(repositoryId);
    }
    validatePublication(type, config, ownerId, repositoryId);
  }

  private void validateProfile(ProfileBadgeConfig config, Long repositoryId) {
    if (repositoryId != null) {
      throw ApiException.validation("Profile badge must not bind a repository");
    }
    validateMetrics(config.metrics(), PROFILE_ALLOWED, config.format());
  }

  private void validateRepository(RepositoryBadgeConfig config, long ownerId, Long repositoryId) {
    if (repositoryId == null) {
      throw ApiException.validation("Repository badge requires repositoryId");
    }
    Repository repo = repositories.get(repositoryId);
    if (repo.ownerId() != ownerId) {
      throw ApiException.validation("Repository does not belong to owner");
    }
    if (config.metrics().contains(BadgeMetric.PROFILE_VIEWS)) {
      throw ApiException.validation("Repository badge cannot include Profile views");
    }
    validateMetrics(config.metrics(), REPOSITORY_ALLOWED, config.format());
  }

  private void validatePortfolio(PortfolioGrowthConfig config, Long repositoryId) {
    if (repositoryId != null) {
      throw ApiException.validation("Portfolio growth badge must not bind a repository");
    }
    if (!PORTFOLIO_ALLOWED.contains(config.metric())) {
      throw ApiException.validation("Unsupported portfolio metric: " + config.metric());
    }
  }

  private void validateTop(TopRepositoriesConfig config, long ownerId, Long repositoryId) {
    if (repositoryId != null) {
      throw ApiException.validation("Top repositories badge must not bind a single repository");
    }
    if (!TOP_COUNTS.contains(config.count())) {
      throw ApiException.validation("Top count must be 3, 5, or 10 (legacy 4 or 6 allowed)");
    }
    if (!TOP_RANK.contains(config.rankBy())) {
      throw ApiException.validation("Unsupported rank metric: " + config.rankBy());
    }
    if (config.selectionMode() == TopRepositoriesConfig.SelectionMode.MANUAL) {
      if (config.repositoryIds().isEmpty()) {
        throw ApiException.validation("Manual top repositories requires repositoryIds");
      }
      if (config.repositoryIds().size() > config.count()) {
        throw ApiException.validation("Manual selection exceeds top count");
      }
      Set<Long> seen = new HashSet<>();
      for (Long id : config.repositoryIds()) {
        if (id == null || !seen.add(id)) {
          throw ApiException.validation("Duplicate repository in top selection");
        }
        Repository repo = repositories.get(id);
        if (repo.ownerId() != ownerId) {
          throw ApiException.validation("Selected repository does not belong to owner");
        }
      }
    }
  }

  private void validateViewCounter(Long repositoryId) {
    if (repositoryId != null) {
      throw ApiException.validation("View counter must not bind a repository");
    }
  }

  private void validateMetrics(
      List<BadgeMetric> metrics, Set<BadgeMetric> allowed, BadgeFormat format) {
    if (metrics == null || metrics.isEmpty()) {
      throw ApiException.validation("At least one metric is required");
    }
    if (format == BadgeFormat.COMPACT && metrics.size() > 6) {
      throw ApiException.validation("Compact badge supports at most 6 metrics");
    }
    // Profile offers 10 (stats + profile extras + traffic); repository offers 8.
    if (format == BadgeFormat.STATISTICS_CARD && metrics.size() > 10) {
      throw ApiException.validation("Statistics card supports at most 10 metrics");
    }
    Set<BadgeMetric> seen = EnumSet.noneOf(BadgeMetric.class);
    for (BadgeMetric metric : metrics) {
      if (!allowed.contains(metric)) {
        throw ApiException.validation("Metric not allowed: " + metric);
      }
      if (!seen.add(metric)) {
        throw ApiException.validation("Duplicate metric: " + metric);
      }
    }
  }

  private void validatePublication(
      BadgeType type, BadgeConfig config, long ownerId, Long repositoryId) {
    List<Set<BadgePublicationDependencyResolver.Module>> groups = dependencies.sourceGroups(config);
    if (groups.isEmpty()) {
      return;
    }
    List<Repository> candidates = dependencies.candidates(type, config, ownerId, repositoryId);
    if (candidates.isEmpty()) {
      throw ApiException.validation("Badge has no publicly available repository source");
    }
    boolean everyCandidateRequired =
        type == BadgeType.REPOSITORY
            || (config instanceof TopRepositoriesConfig top
                && top.selectionMode() == TopRepositoriesConfig.SelectionMode.MANUAL);
    if (everyCandidateRequired) {
      for (Repository candidate : candidates) {
        for (Set<BadgePublicationDependencyResolver.Module> group : groups) {
          requireAllowed(candidate.id(), group);
        }
      }
      return;
    }
    for (Set<BadgePublicationDependencyResolver.Module> group : groups) {
      if (candidates.stream().noneMatch(candidate -> allowed(candidate.id(), group))) {
        throw ApiException.validation("Required public badge data is not published");
      }
    }
  }

  private void requireAllowed(
      long repositoryId, Set<BadgePublicationDependencyResolver.Module> modules) {
    if (!allowed(repositoryId, modules)) {
      throw ApiException.validation("Required public badge data is not published");
    }
  }

  private boolean allowed(
      long repositoryId, Set<BadgePublicationDependencyResolver.Module> modules) {
    return modules.stream()
        .allMatch(module ->
            publication.allows(repositoryId, PublicationService.Module.valueOf(module.name())));
  }
}
