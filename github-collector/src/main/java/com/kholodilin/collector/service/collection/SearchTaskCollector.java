package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.service.ObservationCheckpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * {@code SEARCH_QUERY} / {@code TOPIC_WATCH} collector: loads ranked search hits into a draft.
 *
 * <p>A second confirmation read runs only when the tracked repository is missing and either prior
 * history showed it inside the requested top ({@code previouslyInTop=true}) or history is unknown
 * ({@code previouslyInTop=null}). First collect and known prior absence skip the extra request (TZ
 * §7.3).
 *
 * <p>Spring {@code @Service} with constructor injection. Does not parse GitHub JSON or build URLs.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class SearchTaskCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubSource github;

  /**
   * Fills rankings, total results, tracked position, and public-scope flags on {@code draft} for
   * the assigned search / topic job.
   */
  public void collect(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    String query = job.parameters().query();
    log.info("Search collect start query={} type={}", query, job.type());
    int limit = job.parameters().resultLimit() == null ? 50 : job.parameters().resultLimit();
    SearchObservation data =
        checkpoint.get(
            context, "search", SearchObservation.class, () -> github.search(origin, job, "search"));
    draft.totalResults = data.totalCount();
    draft.trackedPosition = data.trackedPosition();
    if (draft.trackedPosition == null && shouldConfirmAbsence(job)) {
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
    log.info(
        "Search collect complete query={} total={} rankings={} trackedPosition={}",
        query,
        draft.totalResults,
        draft.rankings.size(),
        draft.trackedPosition);
  }

  /**
   * Whether a missing tracked position warrants a fresh confirmation read. {@code false} means
   * history already showed absence or position outside the limit; {@code null} keeps the safe
   * confirmation path for old protocol jobs.
   */
  static boolean shouldConfirmAbsence(JobRequest job) {
    Boolean previouslyInTop = job.parameters().previouslyInTop();
    return previouslyInTop == null || previouslyInTop;
  }

  /**
   * Confirms incomplete or truncated search pages; invalidates checkpoints and fails closed when
   * confirmation is still incomplete.
   */
  private SearchObservation confirm(
      CollectionContext context,
      String origin,
      JobRequest job,
      CollectionDraft draft,
      SearchObservation data,
      int limit) {
    if (data.incompleteResults() || data.items().size() < Math.min(limit, draft.totalResults)) {
      checkpoint.invalidate(context, "search");
      IncompleteObservationException incomplete = new IncompleteObservationException();
      log.error(
          "Search incomplete query={} reason=primary_page total={} items={} type={}",
          job.parameters().query(),
          draft.totalResults,
          data.items().size(),
          job.type(),
          incomplete);
      throw incomplete;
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
      IncompleteObservationException incomplete = new IncompleteObservationException();
      log.error(
          "Search incomplete query={} reason=confirmation_page total={} items={} type={}",
          job.parameters().query(),
          draft.totalResults,
          confirmed.items().size(),
          job.type(),
          incomplete);
      throw incomplete;
    }
    return confirmed;
  }
}
