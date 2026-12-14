package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Resolves the repository publication sources used by a typed badge configuration. */
@RequiredArgsConstructor
@Service
public class BadgePublicationDependencyResolver {
  public enum Module {
    DASHBOARD,
    TRAFFIC,
    STATS
  }

  private final RepositoryService repositories;

  public List<Set<Module>> sourceGroups(BadgeConfig config) {
    List<Set<Module>> groups = new ArrayList<>();
    switch (config) {
      case ProfileBadgeConfig profile ->
          profile.metrics().forEach(metric -> addMetricGroup(groups, metric));
      case RepositoryBadgeConfig repository -> {
        groups.add(Set.of(Module.DASHBOARD));
        repository.metrics().forEach(metric -> addMetricGroup(groups, metric));
      }
      case PortfolioGrowthConfig portfolio -> addMetricGroup(groups, portfolio.metric());
      case TopRepositoriesConfig top -> {
        EnumSet<Module> required = EnumSet.of(Module.DASHBOARD, Module.STATS);
        moduleFor(top.rankBy()).ifPresent(required::add);
        groups.add(Set.copyOf(required));
      }
      case MostUsedLanguagesConfig ignored -> groups.add(Set.of(Module.DASHBOARD, Module.STATS));
      case ViewCounterConfig ignored -> {
        // A view counter measures its own loads and has no GitHub repository source.
      }
    }
    return groups.stream().distinct().toList();
  }

  public List<Repository> candidates(
      BadgeType type, BadgeConfig config, long ownerId, Long boundRepositoryId) {
    return repositories.list(false).stream()
        .filter(repository -> repository.ownerId() == ownerId)
        .filter(repository -> includes(type, config, boundRepositoryId, repository))
        .toList();
  }

  public boolean includes(
      BadgeType type, BadgeConfig config, Long boundRepositoryId, Repository repository) {
    return switch (type) {
      case REPOSITORY ->
          config instanceof RepositoryBadgeConfig
              && boundRepositoryId != null
              && boundRepositoryId.equals(repository.id());
      case PROFILE -> config instanceof ProfileBadgeConfig;
      case PORTFOLIO_GROWTH -> config instanceof PortfolioGrowthConfig;
      case TOP_REPOSITORIES ->
          config instanceof TopRepositoriesConfig top && includedByTop(top, repository);
      case VIEW_COUNTER -> false;
      case MOST_USED_LANGUAGES ->
          config instanceof MostUsedLanguagesConfig && repository.trackingEnabled();
    };
  }

  public Set<Module> affectedModules(
      BadgeType type,
      BadgeConfig config,
      Long boundRepositoryId,
      Repository repository,
      Predicate<Module> currentlyAllowed,
      Predicate<Module> proposedAllowed) {
    if (!includes(type, config, boundRepositoryId, repository)) {
      return Set.of();
    }
    EnumSet<Module> reasons = EnumSet.noneOf(Module.class);
    for (Set<Module> group : sourceGroups(config)) {
      if (group.stream().allMatch(currentlyAllowed) && !group.stream().allMatch(proposedAllowed)) {
        group.stream()
            .filter(module -> currentlyAllowed.test(module) && !proposedAllowed.test(module))
            .forEach(reasons::add);
      }
    }
    return Set.copyOf(reasons);
  }

  private static boolean includedByTop(TopRepositoriesConfig config, Repository repository) {
    if (config.excludeArchived() && repository.archived()) {
      return false;
    }
    if (config.excludeForks() && repository.fork()) {
      return false;
    }
    return config.selectionMode() == TopRepositoriesConfig.SelectionMode.AUTOMATIC
        || config.repositoryIds().contains(repository.id());
  }

  private static void addMetricGroup(List<Set<Module>> groups, BadgeMetric metric) {
    moduleFor(metric).ifPresent(module -> groups.add(Set.of(Module.DASHBOARD, module)));
    if (metric == BadgeMetric.REPOSITORIES) {
      groups.add(Set.of(Module.DASHBOARD));
    }
  }

  private static java.util.Optional<Module> moduleFor(BadgeMetric metric) {
    if (metric != null && metric.requiresStatsPublication()) {
      return java.util.Optional.of(Module.STATS);
    }
    if (metric != null && metric.requiresTrafficPublication()) {
      return java.util.Optional.of(Module.TRAFFIC);
    }
    return java.util.Optional.empty();
  }
}
