package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.CollectionContext;
import java.util.EnumMap;
import java.util.Map;

/** Routes an assigned job type to its collection handler. */
final class TaskTypeDispatcher {
  @FunctionalInterface
  interface Handler {
    void collect(CollectionContext context, String origin, JobRequest job, CollectionDraft draft);
  }

  private final Map<TaskType, Handler> handlers = new EnumMap<>(TaskType.class);

  TaskTypeDispatcher put(TaskType type, Handler handler) {
    handlers.put(type, handler);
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
