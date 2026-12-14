package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
/** Ensures required public publication modules exist for a badge config. */
public class BadgePublicationConfigValidator {
  static final String UNPUBLISHED_PUBLIC_DATA =
      "Public badge data is refreshed on a 24-hour cycle, so the badge cannot be shown until that refresh has published current data.";

  private final PublicationService publication;
  private final BadgePublicationDependencyResolver dependencies;

  public void validate(BadgeType type, BadgeConfig config, long ownerId, Long repositoryId) {
    List<Set<BadgePublicationDependencyResolver.Module>> groups = dependencies.sourceGroups(config);
    if (groups.isEmpty()) {
      return;
    }
    List<Repository> candidates = dependencies.candidates(type, config, ownerId, repositoryId);
    if (candidates.isEmpty()) {
      throw ApiException.validation("Badge has no publicly available repository source");
    }
    if (everyCandidateRequired(type, config)) {
      requireAllCandidates(candidates, groups);
      return;
    }
    requireAnyCandidate(candidates, groups);
  }

  private static boolean everyCandidateRequired(BadgeType type, BadgeConfig config) {
    if (type == BadgeType.REPOSITORY) {
      return true;
    }
    return config instanceof TopRepositoriesConfig top
        && top.selectionMode() == TopRepositoriesConfig.SelectionMode.MANUAL;
  }

  private void requireAllCandidates(
      List<Repository> candidates, List<Set<BadgePublicationDependencyResolver.Module>> groups) {
    for (Repository candidate : candidates) {
      for (Set<BadgePublicationDependencyResolver.Module> group : groups) {
        requireAllowed(candidate.id(), group);
      }
    }
  }

  private void requireAnyCandidate(
      List<Repository> candidates, List<Set<BadgePublicationDependencyResolver.Module>> groups) {
    for (Set<BadgePublicationDependencyResolver.Module> group : groups) {
      if (candidates.stream().noneMatch(candidate -> allowed(candidate.id(), group))) {
        throw ApiException.validation(UNPUBLISHED_PUBLIC_DATA);
      }
    }
  }

  private void requireAllowed(
      long repositoryId, Set<BadgePublicationDependencyResolver.Module> modules) {
    if (!allowed(repositoryId, modules)) {
      throw ApiException.validation(UNPUBLISHED_PUBLIC_DATA);
    }
  }

  private boolean allowed(
      long repositoryId, Set<BadgePublicationDependencyResolver.Module> modules) {
    return modules.stream()
        .allMatch(module ->
            publication.allows(repositoryId, PublicationService.Module.valueOf(module.name())));
  }
}
