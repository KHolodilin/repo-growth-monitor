package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.util.BadgeMetricsConfigValidator;
import com.kholodilin.repogrowth.badges.util.BadgeMostUsedLanguagesConfigValidator;
import com.kholodilin.repogrowth.badges.util.BadgeTopConfigValidator;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BadgeConfigValidator {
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
  private final BadgePublicationConfigValidator publicationValidator;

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
      case TopRepositoriesConfig c ->
          BadgeTopConfigValidator.validate(c, ownerId, repositoryId, repositories);
      case ViewCounterConfig c -> validateViewCounter(repositoryId);
      case MostUsedLanguagesConfig c ->
          BadgeMostUsedLanguagesConfigValidator.validate(c, repositoryId);
    }
    publicationValidator.validate(type, config, ownerId, repositoryId);
  }

  private void validateProfile(ProfileBadgeConfig config, Long repositoryId) {
    if (repositoryId != null) {
      throw ApiException.validation("Profile badge must not bind a repository");
    }
    BadgeMetricsConfigValidator.validate(config.metrics(), PROFILE_ALLOWED, config.format());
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
    BadgeMetricsConfigValidator.validate(config.metrics(), REPOSITORY_ALLOWED, config.format());
  }

  private void validatePortfolio(PortfolioGrowthConfig config, Long repositoryId) {
    if (repositoryId != null) {
      throw ApiException.validation("Portfolio growth badge must not bind a repository");
    }
    if (!PORTFOLIO_ALLOWED.contains(config.metric())) {
      throw ApiException.validation("Unsupported portfolio metric: " + config.metric());
    }
  }

  private void validateViewCounter(Long repositoryId) {
    if (repositoryId != null) {
      throw ApiException.validation("View counter must not bind a repository");
    }
  }
}
