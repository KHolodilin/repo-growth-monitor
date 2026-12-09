package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Routes an assigned {@link TaskType} to its collection handler. Fail-closed: every enum constant
 * must be registered before dispatch.
 */
public final class TaskTypeDispatcher {
  @FunctionalInterface
  interface Handler {
    void collect(CollectionContext context, String origin, JobRequest job, CollectionDraft draft);
  }

  private final Map<TaskType, Handler> handlers = new EnumMap<>(TaskType.class);

  TaskTypeDispatcher put(TaskType type, Handler handler) {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(handler, "handler");
    if (handlers.containsKey(type)) {
      throw new IllegalStateException("Duplicate handler for task type: " + type);
    }
    handlers.put(type, handler);
    return this;
  }

  /** Fails closed when any {@link TaskType} lacks a registered handler. */
  TaskTypeDispatcher requireComplete() {
    for (TaskType type : TaskType.values()) {
      if (!handlers.containsKey(type)) {
        throw new IllegalStateException("Missing handler for task type: " + type);
      }
    }
    return this;
  }

  void dispatch(CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    Handler handler = handlers.get(job.type());
    if (handler == null) {
      throw new IllegalStateException("Unsupported task type: " + job.type());
    }
    handler.collect(context, origin, job, draft);
  }
}
