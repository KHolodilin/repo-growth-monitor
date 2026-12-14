package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import jakarta.annotation.PostConstruct;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Routes an assigned {@link TaskType} to its collection handler. Fail-closed: every enum constant
 * must be registered before dispatch. Handlers are dedicated collectors — this class never calls
 * {@link AssignedTaskCollectionService}.
 */
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@Service
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class TaskTypeDispatcher {
  @FunctionalInterface
  public interface Handler {
    void collect(CollectionContext context, String origin, JobRequest job, CollectionDraft draft);
  }

  private final StatsTaskCollector stats;
  private final GrowthEventsTaskCollector growthEvents;
  private final DiscoveryTaskCollector discovery;
  private final AccessCheckCollector accessChecks;
  private final TrafficTaskCollector traffic;
  private final LanguagesTaskCollector languages;
  private final PopularSourcesTaskCollector popularSources;
  private final SearchTaskCollector searches;
  private final Map<TaskType, Handler> handlers = new EnumMap<>(TaskType.class);

  /** Test / manual registry construction without Spring collaborators. */
  public TaskTypeDispatcher() {
    this.stats = null;
    this.growthEvents = null;
    this.discovery = null;
    this.accessChecks = null;
    this.traffic = null;
    this.languages = null;
    this.popularSources = null;
    this.searches = null;
  }

  @PostConstruct
  void registerFromCollaborators() {
    if (stats == null) {
      return;
    }
    put(TaskType.STATS, stats::collect);
    put(TaskType.GROWTH_EVENTS, growthEvents::collect);
    put(TaskType.DISCOVER_REPOSITORIES, discovery::collect);
    put(TaskType.CHECK_GITHUB_ACCESS, accessChecks::collect);
    put(TaskType.TRAFFIC, traffic::collect);
    put(TaskType.LANGUAGES, languages::collect);
    put(TaskType.REFERRERS, popularSources::collect);
    put(TaskType.POPULAR_PATHS, popularSources::collect);
    put(TaskType.SEARCH_QUERY, searches::collect);
    put(TaskType.TOPIC_WATCH, searches::collect);
    requireComplete();
  }

  public TaskTypeDispatcher put(TaskType type, Handler handler) {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(handler, "handler");
    if (handlers.containsKey(type)) {
      throw new IllegalStateException("Duplicate handler for task type: " + type);
    }
    handlers.put(type, handler);
    return this;
  }

  /** Fails closed when any {@link TaskType} lacks a registered handler. */
  public TaskTypeDispatcher requireComplete() {
    for (TaskType type : TaskType.values()) {
      if (!handlers.containsKey(type)) {
        throw new IllegalStateException("Missing handler for task type: " + type);
      }
    }
    return this;
  }

  public void dispatch(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    Handler handler = handlers.get(job.type());
    if (handler == null) {
      throw new IllegalStateException("Unsupported task type: " + job.type());
    }
    handler.collect(context, origin, job, draft);
  }
}
