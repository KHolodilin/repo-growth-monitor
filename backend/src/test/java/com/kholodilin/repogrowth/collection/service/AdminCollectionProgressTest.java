package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.service.DashboardResponse;
import com.kholodilin.repogrowth.catalog.service.DashboardResponse.ActiveCollection;
import com.kholodilin.repogrowth.catalog.service.DashboardResponse.DashboardState;
import com.kholodilin.repogrowth.catalog.service.DashboardResponse.Highlights;
import com.kholodilin.repogrowth.catalog.service.DashboardResponse.PortfolioStats;
import com.kholodilin.repogrowth.catalog.service.DashboardResponse.RepositoryRow;
import com.kholodilin.repogrowth.collection.model.AdminCollectionTask;
import com.kholodilin.repogrowth.collection.repository.AdminCollectionProgressJdbcRepository;
import java.time.Instant;
import java.time.LocalDate;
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
  void returnsSameDashboardWhenNullOrEmpty() {
    assertThat(overlay.apply(null)).isNull();
    DashboardResponse empty = dashboard(List.of());
    assertThat(overlay.apply(empty)).isSameAs(empty);
  }

  @Test
  void returnsSameDashboardWhenNoActiveTasks() {
    DashboardResponse input = dashboard(List.of(row(1L, "IDLE")));
    when(progress.activeTasks(anyList())).thenReturn(List.of());
    assertThat(overlay.apply(input)).isSameAs(input);
  }

  @Test
  void overlaysRunningStatusAndMapsJobStates() {
    DashboardResponse input =
        dashboard(List.of(row(1L, "IDLE"), row(2L, "IDLE"), row(3L, "IDLE")));
    when(progress.activeTasks(List.of(1L, 2L, 3L)))
        .thenReturn(
            List.of(
                new AdminCollectionTask(1L, "STATS", "SUCCEEDED"),
                new AdminCollectionTask(1L, "TRAFFIC", "READY"),
                new AdminCollectionTask(2L, "EVENTS", "FAILED"),
                new AdminCollectionTask(2L, "TRAFFIC", "ACCEPTED"),
                new AdminCollectionTask(2L, "STATS", "RETRY")));

    DashboardResponse out = overlay.apply(input);

    assertThat(out.activeCollection()).isEqualTo(new ActiveCollection("RUNNING", 1, 5));
    RepositoryRow first =
        out.repositories().stream().filter(r -> r.id() == 1L).findFirst().orElseThrow();
    assertThat(first.collectionStatus()).isEqualTo("RUNNING");
    assertThat(first.jobs())
        .extracting(DashboardResponse.JobStatus::jobType)
        .containsExactly("REPOSITORY_STATS", "TRAFFIC");
    assertThat(first.jobs())
        .extracting(DashboardResponse.JobStatus::status)
        .containsExactly("SUCCESS", "PLANNED");

    RepositoryRow second =
        out.repositories().stream().filter(r -> r.id() == 2L).findFirst().orElseThrow();
    assertThat(second.jobs())
        .extracting(DashboardResponse.JobStatus::status)
        .containsExactly("FAILED", "PLANNED", "PLANNED");

    RepositoryRow untouched =
        out.repositories().stream().filter(r -> r.id() == 3L).findFirst().orElseThrow();
    assertThat(untouched.collectionStatus()).isEqualTo("IDLE");
    assertThat(untouched.jobs()).isEmpty();
  }

  private static DashboardResponse dashboard(List<RepositoryRow> repositories) {
    return new DashboardResponse(
        "7d",
        LocalDate.parse("2026-01-01"),
        LocalDate.parse("2026-01-07"),
        Instant.parse("2026-01-07T12:00:00Z"),
        DashboardState.READY,
        null,
        null,
        null,
        null,
        List.of(),
        repositories,
        Highlights.none(),
        PortfolioStats.empty());
  }

  private static RepositoryRow row(long id, String status) {
    return new RepositoryRow(
        id,
        "acme/demo-" + id,
        1L,
        2L,
        3L,
        4,
        5,
        1.5,
        status,
        List.of(),
        false,
        Instant.parse("2026-01-01T00:00:00Z"),
        "ACTIVE",
        1,
        2,
        true,
        false,
        null);
  }
}
