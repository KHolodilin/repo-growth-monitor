package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.collection.model.IngestionCollectionTaskRow;
import com.kholodilin.repogrowth.events.service.GrowthEventApply;
import com.kholodilin.repogrowth.stats.service.LanguageSnapshotApply;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Dispatches a successful collector snapshot onto scenario handlers. Discovery is owned here;
 * traffic/stats/rank/sources handlers are supplied by the ingestion orchestrator that holds those
 * collaborators.
 */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class SuccessfulCollectionDispatcher {
  private final DiscoveryResultApplier discovery;
  private final GrowthEventApply growthEvents;
  private final LanguageSnapshotApply languages;

  public void apply(
      IngestionCollectionTaskRow task,
      long taskId,
      Long repositoryId,
      JobRequest job,
      Snapshot snapshot,
      ResultDelivery result,
      Consumer<Long> traffic,
      BiConsumer<Long, JobRequest> sources,
      StatsHandler stats,
      RankHandler ranks) {
    TaskType type = job.type();
    if (type == TaskType.DISCOVER_REPOSITORIES) {
      discovery.discover(job, snapshot);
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
          repository, task.configurationSnapshotJson(), job.repository().owner(), snapshot);
      return;
    }
    if (type == TaskType.LANGUAGES) {
      languages.applySuccess(
          repository,
          result.eventId().toString(),
          snapshot.observedAt(),
          Objects.requireNonNull(snapshot.languages(), "languages"));
      return;
    }
    if (isRank(type)) {
      ranks.apply(taskId, repository, job, snapshot, task.targetKey());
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
