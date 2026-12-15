package com.kholodilin.collector.util;

import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.WorkQueue;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** Maps every known {@link TaskType} onto exactly one {@link WorkQueue}. */
public final class WorkQueueRouter {
  private static final Map<TaskType, WorkQueue> ROUTES = routes();

  private WorkQueueRouter() {}

  public static WorkQueue of(TaskType type) {
    Objects.requireNonNull(type, "type");
    WorkQueue queue = ROUTES.get(type);
    if (queue == null) {
      throw new IllegalArgumentException("No work queue for " + type);
    }
    return queue;
  }

  private static Map<TaskType, WorkQueue> routes() {
    Map<TaskType, WorkQueue> routes = new EnumMap<>(TaskType.class);
    routes.put(TaskType.STATS, WorkQueue.METRICS);
    routes.put(TaskType.LANGUAGES, WorkQueue.METRICS);
    routes.put(TaskType.TRAFFIC, WorkQueue.TRAFFIC);
    routes.put(TaskType.REFERRERS, WorkQueue.TRAFFIC);
    routes.put(TaskType.POPULAR_PATHS, WorkQueue.TRAFFIC);
    routes.put(TaskType.SEARCH_QUERY, WorkQueue.SEARCH);
    routes.put(TaskType.TOPIC_WATCH, WorkQueue.SEARCH);
    routes.put(TaskType.GROWTH_EVENTS, WorkQueue.HEAVY);
    routes.put(TaskType.DISCOVER_REPOSITORIES, WorkQueue.HEAVY);
    routes.put(TaskType.CHECK_GITHUB_ACCESS, WorkQueue.SERVICE);
    return Map.copyOf(routes);
  }
}
