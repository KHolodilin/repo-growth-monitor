package com.kholodilin.repogrowth.search.service;

import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.search.model.SearchResult;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class RepositoryEnricher {

  private final CatalogSnapshotApply catalog;
  private final ActivityClassifier activityClassifier;

  public RepositoryEnricher(CatalogSnapshotApply catalog, ActivityClassifier activityClassifier) {
    this.catalog = catalog;
    this.activityClassifier = activityClassifier;
  }

  public SearchResult fromRanking(long searchRunId, int position, RankedRepository item) {
    String ownerLogin = item.ownerLogin() == null ? "" : item.ownerLogin();
    Instant activityAt = item.pushedAt();
    String htmlUrl =
        item.htmlUrl() != null ? item.htmlUrl() : "https://github.com/" + item.fullName();
    SearchResult snapshot =
        new SearchResult(
            null,
            searchRunId,
            position,
            Long.parseLong(item.githubId()),
            item.fullName(),
            ownerLogin,
            Math.toIntExact(item.stars()),
            0,
            Math.toIntExact(item.forks()),
            0,
            item.language(),
            item.description(),
            htmlUrl,
            item.createdAt(),
            item.updatedAt(),
            activityAt,
            activityClassifier.classify(activityAt),
            null);
    Repository cached = catalog.findByGithubId(Long.parseLong(item.githubId())).orElse(null);
    if (cached != null && cached.enrichedAt() != null) {
      return applyCache(snapshot, cached);
    }
    return snapshot;
  }

  private SearchResult applyCache(SearchResult snapshot, Repository cached) {
    Instant activityAt = cached.activityAt() != null ? cached.activityAt() : snapshot.activityAt();
    ActivityStatus status = activityClassifier.classify(cached.archived(), activityAt);
    return new SearchResult(
        snapshot.id(),
        snapshot.searchRunId(),
        snapshot.position(),
        snapshot.githubRepositoryId(),
        cached.fullName(),
        snapshot.owner(),
        cached.stars(),
        cached.watchers(),
        cached.forks(),
        cached.contributors(),
        cached.language() != null ? cached.language() : snapshot.language(),
        cached.description() != null ? cached.description() : snapshot.description(),
        snapshot.htmlUrl(),
        cached.githubCreatedAt() != null
            ? cached.githubCreatedAt()
            : snapshot.repositoryCreatedAt(),
        cached.githubUpdatedAt() != null
            ? cached.githubUpdatedAt()
            : snapshot.repositoryUpdatedAt(),
        activityAt,
        status,
        cached.enrichedAt());
  }
}
