package com.kholodilin.collector.util;

import com.kholodilin.collector.model.WorkQueue;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Cross-lane fairness for a single HTTP slot of one quota subject (TZ §4.1 / U03). Each ready lane
 * has weight 1 by default; among continuously ready lanes each gets a turn within {@code N}
 * grants.
 */
public final class HttpSlotFairScheduler {
  private final ReentrantLock lock = new ReentrantLock();
  private final Condition wake = lock.newCondition();
  private final Map<WorkQueue, Integer> waiters = new EnumMap<>(WorkQueue.class);
  private final Map<WorkQueue, Integer> weights = new EnumMap<>(WorkQueue.class);
  private final List<WorkQueue> turnOrder = new ArrayList<>();
  private int cursor;

  public HttpSlotFairScheduler() {
    for (WorkQueue queue : WorkQueue.values()) {
      waiters.put(queue, 0);
      weights.put(queue, 1);
      turnOrder.add(queue);
    }
  }

  /** Blocks until this lane wins the next fair turn among ready lanes. */
  public void acquire(WorkQueue lane) throws InterruptedException {
    Objects.requireNonNull(lane, "lane");
    lock.lock();
    try {
      waiters.merge(lane, 1, Integer::sum);
      while (!isNext(lane)) {
        wake.await();
      }
      waiters.merge(lane, -1, Integer::sum);
      advancePast(lane);
    } finally {
      lock.unlock();
    }
  }

  /** Non-blocking grant used by unit tests and callers that already hold readiness. */
  public boolean tryAcquire(WorkQueue lane) {
    Objects.requireNonNull(lane, "lane");
    lock.lock();
    try {
      if (!isNext(lane) && hasOtherReady(lane)) {
        return false;
      }
      if (waiters.getOrDefault(lane, 0) > 0) {
        waiters.merge(lane, -1, Integer::sum);
      }
      advancePast(lane);
      wake.signalAll();
      return true;
    } finally {
      lock.unlock();
    }
  }

  public void markReady(WorkQueue lane) {
    Objects.requireNonNull(lane, "lane");
    lock.lock();
    try {
      waiters.merge(lane, 1, Integer::sum);
      wake.signalAll();
    } finally {
      lock.unlock();
    }
  }

  public void markNotReady(WorkQueue lane) {
    Objects.requireNonNull(lane, "lane");
    lock.lock();
    try {
      waiters.put(lane, 0);
      wake.signalAll();
    } finally {
      lock.unlock();
    }
  }

  /** Ordered grants for continuously ready lanes with equal weight (test helper). */
  public List<WorkQueue> nextGrants(int count, List<WorkQueue> ready) {
    Objects.requireNonNull(ready, "ready");
    lock.lock();
    try {
      for (WorkQueue q : WorkQueue.values()) {
        waiters.put(q, 0);
      }
      for (WorkQueue q : ready) {
        waiters.put(q, 1);
      }
      List<WorkQueue> out = new ArrayList<>(count);
      for (int i = 0; i < count; i++) {
        WorkQueue next = nextReady();
        if (next == null) {
          break;
        }
        out.add(next);
        advancePast(next);
      }
      return List.copyOf(out);
    } finally {
      lock.unlock();
    }
  }

  private boolean isNext(WorkQueue lane) {
    WorkQueue next = nextReady();
    return next == lane;
  }

  private boolean hasOtherReady(WorkQueue lane) {
    for (Map.Entry<WorkQueue, Integer> e : waiters.entrySet()) {
      if (e.getKey() != lane && e.getValue() > 0) {
        return true;
      }
    }
    return false;
  }

  private WorkQueue nextReady() {
    int size = turnOrder.size();
    for (int i = 0; i < size; i++) {
      int idx = Math.floorMod(cursor + i, size);
      WorkQueue candidate = turnOrder.get(idx);
      if (waiters.getOrDefault(candidate, 0) > 0) {
        return candidate;
      }
    }
    return null;
  }

  private void advancePast(WorkQueue granted) {
    int size = turnOrder.size();
    for (int i = 0; i < size; i++) {
      int idx = Math.floorMod(cursor + i, size);
      if (turnOrder.get(idx) == granted) {
        cursor = Math.floorMod(idx + 1, size);
        return;
      }
    }
  }
}
