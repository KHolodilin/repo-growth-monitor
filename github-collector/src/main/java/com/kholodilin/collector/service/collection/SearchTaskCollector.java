package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.service.ObservationCheckpoint;
import com.kholodilin.collector.service.SharedObservationRegistry;
import com.kholodilin.collector.service.SharedObservationRegistry.Key;
import com.kholodilin.collector.util.SearchCompleteness;
import com.kholodilin.collector.util.SearchObservationKey;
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
  private final SharedObservationRegistry sharedObservations;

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
            context, "search", SearchObservation.class, () -> loadSearch(origin, job, "search"));
    // Per-consumer position — shared page must not copy another repo's trackedPosition.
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
  /**
   * Public pages share one scope across credentials. Private reads stay on the repository
   * authorization context so different clients cannot reuse each other's results (TZ §7.3).
   */
  static String accessScope(JobRequest job) {
    if (job.parameters() != null && job.parameters().publicOnly()) {
      return "public";
    }
    if (job.authorization() == null) {
      return "legacy";
    }
    return job.authorization().context() + "/" + job.authorization().credentialRef();
  }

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
    if (!SearchCompleteness.mayRecordAbsence(data, limit)) {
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
            () -> loadSearch(origin, job, "search-confirmation"));
    draft.totalResults = confirmed.totalCount();
    draft.trackedPosition = confirmed.trackedPosition();
    if (draft.trackedPosition == null && !SearchCompleteness.mayRecordAbsence(confirmed, limit)) {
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

  /**
   * Loads a search page, coalescing identical query keys across jobs in the same access scope.
   * Confirmation keys stay distinct so the second read is never served from the primary cache.
   * Tracked position is always recomputed for the current repository (TZ §7.3).
   */
  private SearchObservation loadSearch(String origin, JobRequest job, String checkpointKey) {
    if (sharedObservations == null) {
      return github.search(origin, job, checkpointKey);
    }
    String access = accessScope(job);
    String identity = SearchObservationKey.of("api.github.com", access, job);
    if ("search-confirmation".equals(checkpointKey)) {
      identity = identity + "|confirm";
    }
    Key key =
        new Key(
            checkpointKey.equals("search-confirmation") ? "search-confirmation" : "search",
            "api.github.com",
            identity,
            "search-v1",
            access,
            "rv1",
            "vg1");
    SearchObservation shared =
        sharedObservations.joinOrLoad(
            key, SearchObservation.class, () -> github.search(origin, job, checkpointKey));
    return withTrackedPosition(shared, job.repository().githubId());
  }

  static SearchObservation withTrackedPosition(SearchObservation shared, String trackedGithubId) {
    Integer position = null;
    int rank = 1;
    for (SearchObservation.Hit hit : shared.items()) {
      if (trackedGithubId != null && trackedGithubId.equals(hit.id())) {
        position = rank;
        break;
      }
      rank++;
    }
    return new SearchObservation(
        shared.totalCount(),
        shared.incompleteResults(),
        shared.items(),
        position,
        shared.allPublic());
  }
}
