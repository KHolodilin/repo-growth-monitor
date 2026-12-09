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
 * must be registered before dispatch.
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

  private final AssignedTaskCollectionService service;
  private final AccessCheckCollector accessChecks;
  private final SearchTaskCollector searches;
  private final Map<TaskType, Handler> handlers = new EnumMap<>(TaskType.class);

  /** Test / manual registry construction. */
  public TaskTypeDispatcher() {
    this.service = null;
    this.accessChecks = null;
    this.searches = null;
  }

  @PostConstruct
  void registerFromCollaborators() {
    if (service == null) {
      return;
    }
    put(TaskType.STATS, service::collectStats);
    put(TaskType.GROWTH_EVENTS, service::collectGrowthEvents);
    put(TaskType.DISCOVER_REPOSITORIES, service::collectDiscovery);
    put(TaskType.CHECK_GITHUB_ACCESS, accessChecks::collect);
    put(TaskType.TRAFFIC, service::collectTraffic);
    put(TaskType.REFERRERS, service::collectPopularSources);
    put(TaskType.POPULAR_PATHS, service::collectPopularSources);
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
