package com.kholodilin.collector.util;

import com.kholodilin.collector.model.WorkQueue;

/** Thread-bound work lane for HTTP-slot fairness (TZ §4.1). */
public final class WorkQueueContext {
  private static final ThreadLocal<WorkQueue> CURRENT = new ThreadLocal<>();

  private WorkQueueContext() {}

  public static void set(WorkQueue queue) {
    CURRENT.set(queue);
  }

  public static WorkQueue get() {
    return CURRENT.get();
  }

  public static void clear() {
    CURRENT.remove();
  }
}
