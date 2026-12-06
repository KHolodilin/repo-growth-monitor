package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.service.ObservationCheckpoint;

/** Collects SEARCH_QUERY / TOPIC_WATCH observations into a draft. */
final class SearchTaskCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubClient github;

  SearchTaskCollector(ObservationCheckpoint checkpoint, AssignedGithubClient github) {
    this.checkpoint = checkpoint;
    this.github = github;
  }

  void collect(CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    int limit = job.parameters().resultLimit() == null ? 50 : job.parameters().resultLimit();
    SearchObservation data =
        checkpoint.get(
            context, "search", SearchObservation.class, () -> github.search(origin, job, "search"));
    draft.totalResults = data.totalCount();
    draft.trackedPosition = data.trackedPosition();
    if (draft.trackedPosition == null) {
      data = confirm(context, origin, job, draft, data, limit);
    }
    int rank = 1;
    for (var hit : data.items()) {
      draft.rankings.add(
          new RankedRepository(
              hit.id(),
              hit.fullName(),
              rank++,
              hit.stars(),
              hit.forks(),
              hit.ownerLogin(),
              hit.language(),
              hit.description(),
              hit.htmlUrl(),
              hit.createdAt(),
              hit.updatedAt(),
              hit.pushedAt(),
              hit.knownPublic()));
    }
    draft.publicScopeVerified = job.parameters().publicOnly() && data.allPublic();
  }

  private SearchObservation confirm(
      CollectionContext context,
      String origin,
      JobRequest job,
      CollectionDraft draft,
      SearchObservation data,
      int limit) {
    if (data.incompleteResults() || data.items().size() < Math.min(limit, draft.totalResults)) {
      checkpoint.invalidate(context, "search");
      throw new IncompleteObservationException();
    }
    SearchObservation confirmed =
        checkpoint.get(
            context,
            "search-confirmation",
            SearchObservation.class,
            () -> github.search(origin, job, "search-confirmation"));
    draft.totalResults = confirmed.totalCount();
    draft.trackedPosition = confirmed.trackedPosition();
    if (draft.trackedPosition == null
        && (confirmed.incompleteResults()
            || confirmed.items().size() < Math.min(limit, draft.totalResults))) {
      checkpoint.invalidate(context, "search-confirmation");
      throw new IncompleteObservationException();
    }
    return confirmed;
  }
}
