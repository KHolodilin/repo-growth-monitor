package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.WorkQueue;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** U01 — every TaskType maps to exactly one WorkQueue; unknown input is rejected. */
class WorkQueueRouterTest {

  @Test
  void everyKnownTaskTypeMapsToExactlyOneQueue() {
    Map<TaskType, WorkQueue> seen = new EnumMap<>(TaskType.class);
    for (TaskType type : TaskType.values()) {
      WorkQueue queue = WorkQueueRouter.of(type);
      assertThat(queue).isNotNull();
      assertThat(seen.put(type, queue)).isNull();
    }
    assertThat(seen).hasSize(TaskType.values().length);
    assertThat(Set.copyOf(seen.values()))
        .isEqualTo(
            EnumSet.of(
                WorkQueue.METRICS,
                WorkQueue.TRAFFIC,
                WorkQueue.SEARCH,
                WorkQueue.HEAVY,
                WorkQueue.SERVICE));
  }

  @Test
  void metricsLaneHoldsStatsAndLanguagesOnly() {
    assertThat(WorkQueueRouter.of(TaskType.STATS)).isEqualTo(WorkQueue.METRICS);
    assertThat(WorkQueueRouter.of(TaskType.LANGUAGES)).isEqualTo(WorkQueue.METRICS);
  }

  @Test
  void trafficLaneHoldsTrafficFamily() {
    assertThat(WorkQueueRouter.of(TaskType.TRAFFIC)).isEqualTo(WorkQueue.TRAFFIC);
    assertThat(WorkQueueRouter.of(TaskType.REFERRERS)).isEqualTo(WorkQueue.TRAFFIC);
    assertThat(WorkQueueRouter.of(TaskType.POPULAR_PATHS)).isEqualTo(WorkQueue.TRAFFIC);
  }

  @Test
  void searchLaneHoldsQueryAndTopic() {
    assertThat(WorkQueueRouter.of(TaskType.SEARCH_QUERY)).isEqualTo(WorkQueue.SEARCH);
    assertThat(WorkQueueRouter.of(TaskType.TOPIC_WATCH)).isEqualTo(WorkQueue.SEARCH);
  }

  @Test
  void heavyAndServiceLanesAreIsolated() {
    assertThat(WorkQueueRouter.of(TaskType.GROWTH_EVENTS)).isEqualTo(WorkQueue.HEAVY);
    assertThat(WorkQueueRouter.of(TaskType.DISCOVER_REPOSITORIES)).isEqualTo(WorkQueue.HEAVY);
    assertThat(WorkQueueRouter.of(TaskType.CHECK_GITHUB_ACCESS)).isEqualTo(WorkQueue.SERVICE);
  }

  @Test
  void nullTypeIsRejected() {
    assertThatThrownBy(() -> WorkQueueRouter.of(null))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("type");
  }
}
