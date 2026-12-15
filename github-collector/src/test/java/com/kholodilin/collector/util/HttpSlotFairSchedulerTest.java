package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.WorkQueue;
import java.util.List;
import org.junit.jupiter.api.Test;

/** U03 — four continuously ready queues each get a turn within four grants. */
class HttpSlotFairSchedulerTest {
  @Test
  void equalWeightsGiveEachReadyLaneATurnInFourGrants() {
    HttpSlotFairScheduler scheduler = new HttpSlotFairScheduler();
    List<WorkQueue> ready =
        List.of(WorkQueue.METRICS, WorkQueue.TRAFFIC, WorkQueue.SEARCH, WorkQueue.HEAVY);
    List<WorkQueue> grants = scheduler.nextGrants(4, ready);
    assertThat(grants).containsExactlyInAnyOrderElementsOf(ready);
  }

  @Test
  void blockedLaneIsSkipped() {
    HttpSlotFairScheduler scheduler = new HttpSlotFairScheduler();
    List<WorkQueue> grants =
        scheduler.nextGrants(3, List.of(WorkQueue.METRICS, WorkQueue.TRAFFIC));
    assertThat(grants).doesNotContain(WorkQueue.SEARCH);
    assertThat(grants).contains(WorkQueue.METRICS, WorkQueue.TRAFFIC);
  }
}
