package com.kholodilin.collector.util;

import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.WorkQueue;
import java.util.Objects;

/** Maps every known {@link TaskType} onto exactly one {@link WorkQueue}. */
public final class WorkQueueRouter {
  private WorkQueueRouter() {}

  public static WorkQueue of(TaskType type) {
    Objects.requireNonNull(type, "type");
    return switch (type) {
      case STATS, LANGUAGES -> WorkQueue.METRICS;
      case TRAFFIC, REFERRERS, POPULAR_PATHS -> WorkQueue.TRAFFIC;
      case SEARCH_QUERY, TOPIC_WATCH -> WorkQueue.SEARCH;
      case GROWTH_EVENTS, DISCOVER_REPOSITORIES -> WorkQueue.HEAVY;
      case CHECK_GITHUB_ACCESS -> WorkQueue.SERVICE;
    };
  }
}
