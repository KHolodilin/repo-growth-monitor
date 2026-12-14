package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/** Validates Top repositories badge config fields and manual selections. */
public final class BadgeTopConfigValidator {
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

  private BadgeTopConfigValidator() {}

  public static void validate(
      TopRepositoriesConfig config,
      long ownerId,
      Long repositoryId,
      RepositoryService repositories) {
    if (repositoryId != null) {
      throw ApiException.validation("Top repositories badge must not bind a single repository");
    }
    requireCount(config.count());
    requireRank(config.rankBy());
    if (config.selectionMode() == TopRepositoriesConfig.SelectionMode.MANUAL) {
      validateManualSelection(config, ownerId, repositories);
    }
  }

  private static void requireCount(int count) {
    if (!TOP_COUNTS.contains(count)) {
      throw ApiException.validation("Top count must be 3, 5, or 10 (legacy 4 or 6 allowed)");
    }
  }

  private static void requireRank(BadgeMetric rankBy) {
    if (!TOP_RANK.contains(rankBy)) {
      throw ApiException.validation("Unsupported rank metric: " + rankBy);
    }
  }

  private static void validateManualSelection(
      TopRepositoriesConfig config, long ownerId, RepositoryService repositories) {
    if (config.repositoryIds().isEmpty()) {
      throw ApiException.validation("Manual top repositories requires repositoryIds");
    }
    if (config.repositoryIds().size() > config.count()) {
      throw ApiException.validation("Manual selection exceeds top count");
    }
    Set<Long> seen = new HashSet<>();
    for (Long id : config.repositoryIds()) {
      requireUniqueOwned(id, ownerId, seen, repositories);
    }
  }

  private static void requireUniqueOwned(
      Long id, long ownerId, Set<Long> seen, RepositoryService repositories) {
    if (id == null || !seen.add(id)) {
      throw ApiException.validation("Duplicate repository in top selection");
    }
    Repository repo = repositories.get(id);
    if (repo.ownerId() != ownerId) {
      throw ApiException.validation("Selected repository does not belong to owner");
    }
  }
}
