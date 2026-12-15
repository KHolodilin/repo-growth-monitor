package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.WorkQueue;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class HttpSlotFairSchedulerAcquireTest {
  @Test
  void tryAcquireAndMarkReadyNotReady() {
    HttpSlotFairScheduler scheduler = new HttpSlotFairScheduler();
    scheduler.markReady(WorkQueue.METRICS);
    scheduler.markReady(WorkQueue.SEARCH);
    assertThat(scheduler.tryAcquire(WorkQueue.METRICS)).isTrue();
    assertThat(scheduler.tryAcquire(WorkQueue.SEARCH)).isTrue();
    scheduler.markNotReady(WorkQueue.SEARCH);
    assertThat(scheduler.tryAcquire(WorkQueue.METRICS)).isTrue();
  }

  @Test
  void acquireUnblocksEachReadyLane() throws Exception {
    HttpSlotFairScheduler scheduler = new HttpSlotFairScheduler();
    ExecutorService pool = Executors.newFixedThreadPool(4);
    CyclicBarrier barrier = new CyclicBarrier(4);
    CountDownLatch done = new CountDownLatch(4);
    List<WorkQueue> order = new ArrayList<>();
    List<WorkQueue> lanes =
        List.of(WorkQueue.METRICS, WorkQueue.TRAFFIC, WorkQueue.SEARCH, WorkQueue.HEAVY);
    List<Future<?>> futures = new ArrayList<>();
    for (WorkQueue lane : lanes) {
      futures.add(
          pool.submit(
              () -> {
                try {
                  barrier.await(2, TimeUnit.SECONDS);
                  scheduler.acquire(lane);
                  synchronized (order) {
                    order.add(lane);
                  }
                } finally {
                  done.countDown();
                }
                return null;
              }));
    }
    assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
    for (Future<?> f : futures) {
      f.get(1, TimeUnit.SECONDS);
    }
    assertThat(order).containsExactlyInAnyOrderElementsOf(lanes);
    pool.shutdownNow();
  }
}
