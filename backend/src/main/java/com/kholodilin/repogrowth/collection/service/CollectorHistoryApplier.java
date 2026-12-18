package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.collection.model.IngestionCollectionTaskRow;
import com.kholodilin.repogrowth.collection.repository.CollectorHistoryStore;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.credentials.service.OwnerGitHubAccessService;
import com.kholodilin.repogrowth.credentials.service.UserGitHubAccessService;
import com.kholodilin.repogrowth.search.service.SearchRankApply;
import com.kholodilin.repogrowth.stats.service.LanguageSnapshotApply;
import com.kholodilin.repogrowth.stats.service.StatsSnapshotApply;
import com.kholodilin.repogrowth.topics.service.TopicRankApply;
import com.kholodilin.repogrowth.topics.service.TopicWatchSync;
import com.kholodilin.repogrowth.traffic.service.TrafficSnapshotApply;
import java.time.Clock;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Collection orchestration for successful/failed collector results. Delegates persistence to
 * subject-module apply services; does not parse GitHub wire JSON.
 */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectorHistoryApplier {
  private final PublicationService publication;
  private final ObjectProvider<OwnerGitHubAccessService> ownerGitHubAccess;
  private final ObjectProvider<UserGitHubAccessService> userGitHubAccess;
  private final CollectorHistoryStore history;
  private final CatalogSnapshotApply catalog;
  private final TrafficSnapshotApply traffic;
  private final StatsSnapshotApply stats;
  private final LanguageSnapshotApply languages;
  private final Clock clock;
  private final TopicWatchSync watches;
  private final SearchRankApply searchRanks;
  private final TopicRankApply topicRanks;
  private final ObjectProvider<CredentialVault> credentials;
  private final SuccessfulCollectionDispatcher success;

  @org.springframework.transaction.annotation.Transactional
  public void apply(IngestionCollectionTaskRow task, JobRequest job, ResultDelivery result) {
    Long repositoryId = task.repositoryId();
    long taskId = task.id();
    if (applyAccessCheck(task, job, result)) {
      return;
    }
    if ((result.status() == JobState.FAILED || result.status() == JobState.CANCELLED)
        && job.type() == TaskType.DISCOVER_REPOSITORIES) return;
    if (result.status() == JobState.FAILED || result.status() == JobState.CANCELLED) {
      applyFailure(taskId, repositoryId, job, result);
      return;
    }
    applySuccess(task, taskId, repositoryId, job, result);
  }

  private boolean applyAccessCheck(
      IngestionCollectionTaskRow task, JobRequest job, ResultDelivery result) {
    if (job.type() != TaskType.CHECK_GITHUB_ACCESS) {
      return false;
    }
    UUID taskPublicId = task.publicId() != null ? task.publicId() : job.jobId();
    OwnerGitHubAccessService ownerAccess = ownerGitHubAccess.getIfAvailable();
    if (ownerAccess != null) {
      ownerAccess.applyCheckResult(taskPublicId, result);
    }
    UserGitHubAccessService userAccess = userGitHubAccess.getIfAvailable();
    if (userAccess != null) {
      userAccess.applyCheckResult(taskPublicId, result);
    }
    return true;
  }

  private void applyFailure(long taskId, Long repositoryId, JobRequest job, ResultDelivery result) {
    long repository = Objects.requireNonNull(repositoryId, "repository_id");
    if (result.failure().code() == ErrorCode.PERMISSION_DENIED
        && Set.of(TaskType.TRAFFIC, TaskType.REFERRERS, TaskType.POPULAR_PATHS)
            .contains(job.type())) catalog.setTrafficPermissionMissing(repository, true);
    if (job.type() == TaskType.LANGUAGES) {
      var failure = result.failure();
      languages.applyFailure(repository, clock.instant(), failure.code().name(), failure.message());
    }
    recordOutcome(taskId, repository, job, result);
  }

  private void applySuccess(
      IngestionCollectionTaskRow task,
      long taskId,
      Long repositoryId,
      JobRequest job,
      ResultDelivery result) {
    applySnapshot(task, taskId, repositoryId, job, result.snapshot(), result);
    if (recordsLegacyOutcome(job.type()))
      recordOutcome(taskId, requireRepository(repositoryId), job, result);
  }

  private static boolean recordsLegacyOutcome(TaskType type) {
    return type != TaskType.DISCOVER_REPOSITORIES
        && type != TaskType.SEARCH_QUERY
        && type != TaskType.TOPIC_WATCH;
  }

  private void applySnapshot(
      IngestionCollectionTaskRow task,
      long taskId,
      Long repositoryId,
      JobRequest job,
      Snapshot snapshot,
      ResultDelivery result) {
    success.apply(
        task,
        taskId,
        repositoryId,
        job,
        snapshot,
        result,
        repository -> applyTraffic(repository, snapshot),
        (repository, request) -> applySources(repository, request, snapshot),
        this::stats,
        this::rank);
    if (job.type() == TaskType.LANGUAGES) {
      history.upsertSnapshotHeader(
          requireRepository(repositoryId), "LANGUAGES", job.businessDate(), snapshot.observedAt());
    }
  }

  private void applyTraffic(long repository, Snapshot snapshot) {
    traffic.applyTraffic(repository, snapshot);
    catalog.setTrafficPermissionMissing(repository, false);
  }

  private void applySources(long repository, JobRequest job, Snapshot snapshot) {
    var date = traffic.applySources(repository, job.type(), snapshot);
    history.upsertSnapshotHeader(repository, job.type().name(), date, snapshot.observedAt());
    catalog.setTrafficPermissionMissing(repository, false);
  }

  private static long requireRepository(Long repositoryId) {
    return Objects.requireNonNull(repositoryId, "repository_id");
  }

  private void stats(long id, JobRequest job, Snapshot snapshot) {
    var current = catalog.findById(id).orElseThrow();
    var applied = catalog.applyStats(id, snapshot);
    publication.metadata(applied.repositoryId(), applied.remote(), snapshot.observedAt());
    watches.sync(id);
    int contributors =
        StatsSnapshotApply.metric(snapshot, Metric.CONTRIBUTORS, current.contributors());
    Integer watchers =
        StatsSnapshotApply.metricOrPrevious(snapshot, Metric.WATCHERS, current.watchers());
    var remote = Objects.requireNonNull(snapshot.repository());
    stats.applyDaily(
        id,
        job.businessDate(),
        Math.toIntExact(remote.stars()),
        watchers,
        Math.toIntExact(remote.forks()),
        Math.toIntExact(remote.openIssues()),
        contributors,
        snapshot.contributorLogins());
  }

  private void rank(long task, long repository, JobRequest job, Snapshot snapshot, String target) {
    long targetId = CollectionRequestService.targetId(target);
    if (!recipientStillAuthorized(repository, job)) {
      String message = "Credential binding changed before the result was stored";
      if (job.type() == TaskType.TOPIC_WATCH) {
        topicRanks.applyFailure(targetId, repository, job, "ACCESS_REVOKED", message);
      } else {
        searchRanks.applyFailure(targetId, repository, job, "ACCESS_REVOKED", message);
      }
      return;
    }
    long run;
    if (job.type() == TaskType.TOPIC_WATCH)
      run = topicRanks.applySuccess(targetId, repository, job, snapshot);
    else run = searchRanks.applySuccess(targetId, repository, job, snapshot);
    history.insertHistoryMapping(task, job.type().name(), run);
  }

  /**
   * A job collected under a credential may be stored only while that same binding is still active.
   * Jobs with no authorization scope are legacy and stay writable. When the vault is disabled there
   * is no binding to check, so the result stays writable.
   */
  private boolean recipientStillAuthorized(long repositoryId, JobRequest job) {
    AuthorizationScope expected = job.authorization();
    if (expected == null) {
      return true;
    }
    CredentialVault vault = credentials.getIfAvailable();
    if (vault == null) {
      return true;
    }
    return vault
        .activeBinding(repositoryId)
        .filter(active -> expected.context().equals(active.context()))
        .filter(active -> expected.credentialRef().equals(active.credentialRef()))
        .isPresent();
  }

  private void recordOutcome(long task, long repository, JobRequest job, ResultDelivery result) {
    boolean rank = job.type() == TaskType.SEARCH_QUERY || job.type() == TaskType.TOPIC_WATCH;
    if (rank) {
      recordRankFailure(task, repository, job, result);
      return;
    }
    long run = history.ensureLegacyRun(repository, job.businessDate());
    String type = job.type() == TaskType.STATS ? "REPOSITORY_STATS" : job.type().name(),
        state = result.status() == JobState.SUCCEEDED ? "SUCCESS" : "FAILED";
    history.upsertLegacyJob(
        run,
        repository,
        type,
        job.businessDate(),
        state,
        result.failure() == null ? null : result.failure().code().name(),
        result.failure() == null ? null : result.failure().message());
    history.refreshLegacyRun(run);
    history.insertHistoryMapping(task, job.type().name(), run);
  }

  private void recordRankFailure(
      long task, long repository, JobRequest job, ResultDelivery result) {
    long target = CollectionRequestService.targetId(history.targetKeyForTask(task));
    String code = result.failure().code().name();
    String message = result.failure().message();
    if (job.type() == TaskType.SEARCH_QUERY)
      searchRanks.applyFailure(target, repository, job, code, message);
    else topicRanks.applyFailure(target, repository, job, code, message);
    long run = history.ensureLegacyRun(repository, job.businessDate());
    history.upsertLegacyJob(
        run, repository, job.type().name(), job.businessDate(), "FAILED", code, message);
    history.refreshLegacyRun(run);
    history.insertHistoryMapping(task, job.type().name(), run);
  }
}
