package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.collection.model.AdminCollectionTask;
import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay;
import com.kholodilin.repogrowth.collection.repository.AdminCollectionProgressJdbcRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AdminCollectionProgressTest {

  AdminCollectionProgressJdbcRepository progress;
  AdminCollectionProgress overlay;

  @BeforeEach
  void setUp() {
    progress = mock(AdminCollectionProgressJdbcRepository.class);
    overlay = new AdminCollectionProgress(progress);
  }

  @Test
  void emptyIdsYieldEmptyOverlay() {
    assertThat(overlay.forRepositories(List.of()).active()).isNull();
    assertThat(overlay.forRepositories(null).jobsByRepository()).isEmpty();
  }

  @Test
  void noActiveTasksYieldEmptyOverlay() {
    when(progress.activeTasks(anyList())).thenReturn(List.of());
    CollectionProgressOverlay out = overlay.forRepositories(List.of(1L, 2L));
    assertThat(out.active()).isNull();
    assertThat(out.jobsByRepository()).isEmpty();
  }

  @Test
  void overlaysRunningStatusAndMapsJobStates() {
    when(progress.activeTasks(List.of(1L, 2L, 3L)))
        .thenReturn(
            List.of(
                new AdminCollectionTask(1L, "STATS", "SUCCEEDED"),
                new AdminCollectionTask(1L, "TRAFFIC", "READY"),
                new AdminCollectionTask(2L, "EVENTS", "FAILED"),
                new AdminCollectionTask(2L, "TRAFFIC", "ACCEPTED"),
                new AdminCollectionTask(2L, "STATS", "RETRY")));

    CollectionProgressOverlay out = overlay.forRepositories(List.of(1L, 2L, 3L));

    assertThat(out.active().status()).isEqualTo("RUNNING");
    assertThat(out.active().successfulJobs()).isEqualTo(1);
    assertThat(out.active().plannedJobs()).isEqualTo(5);
    assertThat(out.jobsByRepository().get(1L))
        .extracting(CollectionProgressOverlay.JobView::jobType)
        .containsExactly("REPOSITORY_STATS", "TRAFFIC");
    assertThat(out.jobsByRepository().get(1L))
        .extracting(CollectionProgressOverlay.JobView::status)
        .containsExactly("SUCCESS", "PLANNED");
    assertThat(out.jobsByRepository().get(2L))
        .extracting(CollectionProgressOverlay.JobView::status)
        .containsExactly("FAILED", "PLANNED", "PLANNED");
    assertThat(out.jobsByRepository()).doesNotContainKey(3L);
  }
}
