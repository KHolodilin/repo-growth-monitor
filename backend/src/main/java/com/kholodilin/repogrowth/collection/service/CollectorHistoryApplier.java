package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.collection.repository.CollectorHistoryJdbcRepository;
import com.kholodilin.repogrowth.events.service.GrowthEventApply;
import com.kholodilin.repogrowth.search.service.SearchRankApply;
import com.kholodilin.repogrowth.stats.service.StatsSnapshotApply;
import com.kholodilin.repogrowth.topics.service.TopicRankApply;
import com.kholodilin.repogrowth.topics.service.TopicWatchSync;
import com.kholodilin.repogrowth.traffic.service.TrafficSnapshotApply;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Collection orchestration for successful/failed collector results. Delegates persistence to
 * subject-module apply services; does not parse GitHub wire JSON.
 */
@Component
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectorHistoryApplier {
  @Autowired private PublicationService publication;

  @Autowired(required = false)
  private com.kholodilin.repogrowth.credentials.service.CredentialVault credentialVault;

  @Lazy
  @Autowired(required = false)
  private com.kholodilin.repogrowth.credentials.service.OwnerGitHubAccessService ownerGitHubAccess;

  @Lazy
  @Autowired(required = false)
  private com.kholodilin.repogrowth.credentials.service.UserGitHubAccessService userGitHubAccess;

  @Autowired(required = false)
  private com.kholodilin.repogrowth.credentials.service.UserMembershipService memberships;

  private final CollectorHistoryJdbcRepository history;
  private final CatalogSnapshotApply catalog;
  private final TrafficSnapshotApply traffic;
  private final StatsSnapshotApply stats;
  private final TopicWatchSync watches;
  private final GrowthEventApply growthEvents;
  private final SearchRankApply searchRanks;
  private final TopicRankApply topicRanks;

  public CollectorHistoryApplier(
      CollectorHistoryJdbcRepository history,
      CatalogSnapshotApply catalog,
      TrafficSnapshotApply traffic,
      StatsSnapshotApply stats,
      TopicWatchSync watches,
      GrowthEventApply growthEvents,
      SearchRankApply searchRanks,
      TopicRankApply topicRanks) {
    this.history = history;
    this.catalog = catalog;
    this.traffic = traffic;
    this.stats = stats;
    this.watches = watches;
    this.growthEvents = growthEvents;
    this.searchRanks = searchRanks;
    this.topicRanks = topicRanks;
  }

  @org.springframework.transaction.annotation.Transactional
  public void apply(Map<String, Object> task, JobRequest job, ResultDelivery result) {
    Long repositoryId =
        task.get("repository_id") == null ? null : ((Number) task.get("repository_id")).longValue();
    long taskId = ((Number) task.get("id")).longValue();
    if (applyAccessCheck(task, job, result)) {
      return;
    }
    if (result.status() == JobState.FAILED && job.type() == TaskType.DISCOVER_REPOSITORIES) return;
    if (result.status() == JobState.FAILED) {
      applyFailure(taskId, repositoryId, job, result);
      return;
    }
    applySuccess(task, taskId, repositoryId, job, result);
  }

  private boolean applyAccessCheck(
      Map<String, Object> task, JobRequest job, ResultDelivery result) {
    if (job.type() != TaskType.CHECK_GITHUB_ACCESS) {
      return false;
    }
    Object rawPublicId = task.get("public_id");
    UUID taskPublicId = rawPublicId instanceof UUID uuid ? uuid : job.jobId();
    if (ownerGitHubAccess != null) {
      ownerGitHubAccess.applyCheckResult(taskPublicId, result);
    }
    if (userGitHubAccess != null) {
      userGitHubAccess.applyCheckResult(taskPublicId, result);
    }
    return true;
  }

  private void applyFailure(long taskId, Long repositoryId, JobRequest job, ResultDelivery result) {
    long repository = Objects.requireNonNull(repositoryId, "repository_id");
    if (result.failure().code() == ErrorCode.PERMISSION_DENIED
        && Set.of(TaskType.TRAFFIC, TaskType.REFERRERS, TaskType.POPULAR_PATHS)
            .contains(job.type())) catalog.setTrafficPermissionMissing(repository, true);
    recordOutcome(taskId, repository, job, result);
  }

  private void applySuccess(
      Map<String, Object> task,
      long taskId,
      Long repositoryId,
      JobRequest job,
      ResultDelivery result) {
    applySnapshot(task, taskId, repositoryId, job, result.snapshot());
    if (recordsLegacyOutcome(job.type()))
      recordOutcome(taskId, requireRepository(repositoryId), job, result);
  }

  private static boolean recordsLegacyOutcome(TaskType type) {
    return type != TaskType.DISCOVER_REPOSITORIES
        && type != TaskType.SEARCH_QUERY
        && type != TaskType.TOPIC_WATCH;
  }

  private void applySnapshot(
      Map<String, Object> task, long taskId, Long repositoryId, JobRequest job, Snapshot snapshot) {
    CollectorSuccessApplier.apply(
        task,
        taskId,
        repositoryId,
        job,
        snapshot,
        catalog,
        publication,
        credentialVault,
        memberships,
        repository -> applyTraffic(repository, snapshot),
        (repository, request) -> applySources(repository, request, snapshot),
        this::stats,
        this::rank,
        growthEvents);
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
    long run;
    if (job.type() == TaskType.TOPIC_WATCH)
      run = topicRanks.applySuccess(targetId, repository, job, snapshot);
    else run = searchRanks.applySuccess(targetId, repository, job, snapshot);
    history.insertHistoryMapping(task, job.type().name(), run);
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
  }
}
