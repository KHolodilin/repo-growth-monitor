package com.kholodilin.repogrowth.collection.util;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.credentials.service.UserMembershipService;
import com.kholodilin.repogrowth.events.service.GrowthEventApply;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Dispatches a successful collector snapshot onto subject-module apply services. */
public final class CollectorSuccessApplier {
  private CollectorSuccessApplier() {}

  public static void apply(
      Map<String, Object> task,
      long taskId,
      Long repositoryId,
      JobRequest job,
      Snapshot snapshot,
      CatalogSnapshotApply catalog,
      PublicationService publication,
      CredentialVault credentialVault,
      UserMembershipService memberships,
      Consumer<Long> traffic,
      BiConsumer<Long, JobRequest> sources,
      StatsHandler stats,
      RankHandler ranks,
      GrowthEventApply growthEvents) {
    TaskType type = job.type();
    if (type == TaskType.DISCOVER_REPOSITORIES) {
      CollectorDiscoveryApplier.discover(
          catalog, publication, credentialVault, memberships, job, snapshot);
      return;
    }
    if (type == TaskType.CHECK_GITHUB_ACCESS) {
      return;
    }
    long repository = Objects.requireNonNull(repositoryId, "repository_id");
    if (type == TaskType.STATS) {
      stats.apply(repository, job, snapshot);
      return;
    }
    if (type == TaskType.TRAFFIC) {
      traffic.accept(repository);
      return;
    }
    if (isSources(type)) {
      sources.accept(repository, job);
      return;
    }
    if (type == TaskType.GROWTH_EVENTS) {
      growthEvents.apply(
          repository,
          task.get("configuration_snapshot").toString(),
          job.repository().owner(),
          snapshot);
      return;
    }
    if (isRank(type)) {
      ranks.apply(taskId, repository, job, snapshot, (String) task.get("target_key"));
    }
  }

  private static boolean isSources(TaskType type) {
    return type == TaskType.REFERRERS || type == TaskType.POPULAR_PATHS;
  }

  private static boolean isRank(TaskType type) {
    return type == TaskType.SEARCH_QUERY || type == TaskType.TOPIC_WATCH;
  }

  @FunctionalInterface
  public interface StatsHandler {
    void apply(long repositoryId, JobRequest job, Snapshot snapshot);
  }

  @FunctionalInterface
  public interface RankHandler {
    void apply(long taskId, long repositoryId, JobRequest job, Snapshot snapshot, String targetKey);
  }
}
