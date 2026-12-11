package com.kholodilin.repogrowth.badges.service.metrics;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.LanguagesBadgeSettings;
import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesData;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.badges.service.BadgePublicationDependencyResolver;
import com.kholodilin.repogrowth.badges.util.MostUsedLanguagesAggregator;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import com.kholodilin.repogrowth.stats.service.LanguageSnapshotReadService;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Resolves the eligible public repositories of an owner and aggregates their latest successful
 * language snapshots. Eligibility is applied before aggregation and coverage so private, untracked
 * or unpublished sources never affect shares or X/Y.
 */
@Service
@RequiredArgsConstructor
public class MostUsedLanguagesAssembler {
  private final BadgePublicationDependencyResolver dependencies;
  private final BadgePublicFilter publicFilter;
  private final LanguageSnapshotReadService snapshots;
  private final LanguagesBadgeSettings settings;
  private final Clock clock;

  public MostUsedLanguagesData assemble(
      List<Repository> ownerRepositories, MostUsedLanguagesConfig config) {
    List<Repository> eligible = eligible(ownerRepositories, config);
    Map<Long, RepositoryLanguageSnapshot> latest =
        eligible.isEmpty()
            ? Map.of()
            : snapshots.latestSuccessByRepositoryIds(
                eligible.stream().map(Repository::id).toList());
    List<RepositoryLanguageSnapshot> used =
        eligible.stream().map(repo -> latest.get(repo.id())).filter(Objects::nonNull).toList();
    return MostUsedLanguagesAggregator.aggregate(
        used, eligible.size(), config.count(), clock.instant(), settings.staleAfter());
  }

  private List<Repository> eligible(
      List<Repository> ownerRepositories, MostUsedLanguagesConfig config) {
    List<Repository> collected =
        ownerRepositories.stream()
            .filter(
                repo -> dependencies.includes(BadgeType.MOST_USED_LANGUAGES, config, null, repo))
            .toList();
    Map<Long, Repository> byGithubId = new LinkedHashMap<>();
    for (Repository repo : publicFilter.filterDashboardAndStats(collected)) {
      byGithubId.putIfAbsent(repo.githubId(), repo);
    }
    return List.copyOf(byGithubId.values());
  }
}
