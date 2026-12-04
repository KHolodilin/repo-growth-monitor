package com.kholodilin.repogrowth.portfolio.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay;
import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay.ActiveSummary;
import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay.JobView;
import com.kholodilin.repogrowth.collection.service.AdminCollectionProgress;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.ActiveCollection;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.DashboardState;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.DashboardSummary;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.Highlights;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PartialData;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PortfolioStats;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.RepositoryRow;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.StarsMetric;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService.ScopedDashboard;
import com.kholodilin.repogrowth.traffic.model.MetricValue;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PortfolioDashboardControllerTest {
  private PortfolioDashboardService dashboard;
  private CurrentUserAccess currentUser;
  private AdminCollectionProgress progress;
  private PortfolioDashboardController controller;

  @BeforeEach
  void setUp() {
    dashboard = mock(PortfolioDashboardService.class);
    currentUser = mock(CurrentUserAccess.class);
    progress = mock(AdminCollectionProgress.class);
    when(currentUser.canSeePrivateRepositories()).thenReturn(true);
    controller =
        new PortfolioDashboardController(dashboard, currentUser, mock(OwnerAccessPolicy.class));
    ReflectionTestUtils.setField(controller, "progress", progress);
  }

  @Test
  void portfolioDelegatesToDashboardService() {
    var snapshot = mock(PortfolioDashboardService.PortfolioSnapshot.class);
    when(dashboard.portfolio("7d", true)).thenReturn(snapshot);

    assertThat(controller.portfolio("7d")).isSameAs(snapshot);
    verify(dashboard).portfolio("7d", true);
  }

  @Test
  void dashboardWithoutProgressBeanReturnsServiceResult() {
    ReflectionTestUtils.setField(controller, "progress", null);
    DashboardResponse response = sampleDashboard(List.of(row(13L)));
    stubDashboard(response, Set.of(13L));

    assertThat(controller.dashboard("7d", null, null)).isSameAs(response);
  }

  @Test
  void dashboardMergeSkippedWhenCallerDoesNotAdministerVisibleRepositories() {
    DashboardResponse empty = sampleDashboard(List.of(row(13L)));
    stubDashboard(empty, Set.of());

    assertThat(controller.dashboard("7d", null, null)).isSameAs(empty);
    verifyNoInteractions(progress);
  }

  @Test
  void dashboardMergeSkippedWhenOverlayHasNothingToApply() {
    DashboardResponse response = sampleDashboard(List.of(row(13L)));
    stubDashboard(response, Set.of(13L));
    when(progress.forRepositories(anyList()))
        .thenReturn(new CollectionProgressOverlay(null, Map.of()));

    assertThat(controller.dashboard("7d", null, null)).isSameAs(response);
  }

  @Test
  void dashboardMergesActiveCollectionAndRunningJobs() {
    RepositoryRow idle = row(13L);
    RepositoryRow other = row(14L);
    DashboardResponse response =
        sampleDashboard(List.of(idle, other), new ActiveCollection("IDLE", 0, 0));
    stubDashboard(response, Set.of(13L));
    when(progress.forRepositories(List.of(13L)))
        .thenReturn(
            new CollectionProgressOverlay(
                new ActiveSummary("RUNNING", 2, 5),
                Map.of(
                    13L,
                    List.of(new JobView("TRAFFIC", "RUNNING", null)),
                    14L,
                    List.of(new JobView("TRAFFIC", "FAILED", "foreign reason")))));

    DashboardResponse merged = controller.dashboard("7d", null, null);

    assertThat(merged.activeCollection()).isEqualTo(new ActiveCollection("RUNNING", 2, 5));
    assertThat(merged.repositories()).hasSize(2);
    RepositoryRow updated =
        merged.repositories().stream().filter(r -> r.id() == 13L).findFirst().orElseThrow();
    assertThat(updated.collectionStatus()).isEqualTo("RUNNING");
    assertThat(updated.jobs()).hasSize(1);
    assertThat(updated.jobs().getFirst().jobType()).isEqualTo("TRAFFIC");
    assertThat(merged.repositories().stream().filter(r -> r.id() == 14L).findFirst())
        .contains(other);
  }

  @Test
  void dashboardKeepsExistingActiveWhenOverlayActiveMissing() {
    DashboardResponse response =
        sampleDashboard(List.of(row(13L)), new ActiveCollection("IDLE", 1, 1));
    stubDashboard(response, Set.of(13L));
    when(progress.forRepositories(anyList()))
        .thenReturn(
            new CollectionProgressOverlay(
                null, Map.of(13L, List.of(new JobView("STATS", "FAILED", "boom")))));

    DashboardResponse merged = controller.dashboard("7d", null, null);

    assertThat(merged.activeCollection()).isEqualTo(new ActiveCollection("IDLE", 1, 1));
    assertThat(merged.repositories().getFirst().jobs().getFirst().errorMessage()).isEqualTo("boom");
  }

  private void stubDashboard(DashboardResponse response, Set<Long> collectionRepositoryIds) {
    when(dashboard.dashboard(eq("7d"), eq(null), anyBoolean(), eq(Set.of())))
        .thenReturn(new ScopedDashboard(response, collectionRepositoryIds));
  }

  private static DashboardResponse sampleDashboard(List<RepositoryRow> rows) {
    return sampleDashboard(rows, null);
  }

  private static DashboardResponse sampleDashboard(
      List<RepositoryRow> rows, ActiveCollection active) {
    LocalDate day = LocalDate.of(2026, 11, 29);
    MetricValue zero = new MetricValue(0L, null);
    return new DashboardResponse(
        "7d",
        day.minusDays(6),
        day,
        Instant.parse("2026-11-29T10:00:00Z"),
        DashboardState.READY,
        new PartialData(false, null),
        null,
        active,
        new DashboardSummary(rows.size(), zero, zero, zero, new StarsMetric(0L, null)),
        List.of(),
        rows,
        Highlights.none(),
        PortfolioStats.empty());
  }

  private static RepositoryRow row(long id) {
    return new RepositoryRow(
        id,
        "acme/repo-" + id,
        1L,
        2L,
        3L,
        4,
        5,
        1.5,
        "IDLE",
        List.of(),
        false,
        Instant.parse("2026-11-29T10:00:00Z"),
        "ACTIVE",
        3,
        5,
        true,
        false,
        null);
  }
}
