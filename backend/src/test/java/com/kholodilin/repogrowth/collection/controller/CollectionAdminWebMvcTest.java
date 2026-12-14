package com.kholodilin.repogrowth.collection.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.collection.service.CollectionRunQueryService;
import com.kholodilin.repogrowth.collection.service.GitHubAccessStatusService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.CollectionRunResponses;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.support.WebMvcTestSecurityConfig;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {CollectionRunResourceController.class, SystemStatusController.class})
@Import(WebMvcTestSecurityConfig.class)
class CollectionAdminWebMvcTest {

  @Autowired MockMvc mockMvc;
  @MockitoBean CollectionRunQueryService collectionRunQueryService;
  @MockitoBean PublicationService publicationService;
  @MockitoBean CurrentUserAccess currentUserAccess;
  @MockitoBean OwnerAccessPolicy ownerAccessPolicy;
  @MockitoBean GitHubAccessStatusService accessStatusService;
  @MockitoBean PlanningWindow planningWindow;

  @BeforeEach
  void stubs() {
    when(ownerAccessPolicy.administeredOwnerIds(any())).thenReturn(Set.of(1L));
    when(planningWindow.businessDate()).thenReturn(LocalDate.of(2026, 9, 23));
    when(planningWindow.zoneId()).thenReturn(ZoneId.of("Europe/Berlin"));
    when(planningWindow.from()).thenReturn(LocalTime.of(9, 30));
    when(planningWindow.to()).thenReturn(LocalTime.of(17, 0));
    when(planningWindow.isOpen()).thenReturn(true);
    when(accessStatusService.status())
        .thenReturn(
            new GitHubAccessStatusService.Status(
                true, GitHubAccessStatusService.TokenState.UNVERIFIED));
    when(collectionRunQueryService.get(eq(1L), any()))
        .thenReturn(
            new CollectionRunResponses.CollectionRunResponse(
                1L,
                13L,
                "2026-09-23",
                "SUCCESS",
                1,
                1,
                0,
                Instant.parse("2026-09-23T06:00:00Z"),
                Instant.parse("2026-09-23T06:00:00Z"),
                List.of(
                    new CollectionRunResponses.CollectionJobResponse(
                        2L,
                        "TRAFFIC",
                        "SUCCESS",
                        1,
                        null,
                        null,
                        Instant.parse("2026-09-23T06:00:00Z"),
                        Instant.parse("2026-09-23T06:00:00Z")))));
    when(collectionRunQueryService.get(eq(99L), any()))
        .thenThrow(ApiException.notFound("Collection run not found"));
  }

  @Test
  void collectionRunReturnsJobsAndNotFound() throws Exception {
    mockMvc
        .perform(get("/api/v1/collection-runs/1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1))
        .andExpect(jsonPath("$.repositoryId").value(13))
        .andExpect(jsonPath("$.jobs[0].jobType").value("TRAFFIC"));
    mockMvc.perform(get("/api/v1/collection-runs/99")).andExpect(status().isNotFound());
  }

  @Test
  void statusReportsCredentialStateWithoutClaimingTheTokenWorks() throws Exception {
    when(accessStatusService.status())
        .thenReturn(
            new GitHubAccessStatusService.Status(
                false, GitHubAccessStatusService.TokenState.MISSING));
    mockMvc
        .perform(get("/api/v1/admin/system/status"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.credentialsConfigured").value(false))
        .andExpect(jsonPath("$.tokenState").value("MISSING"))
        .andExpect(jsonPath("$.planner.timezone").value("Europe/Berlin"))
        .andExpect(jsonPath("$.planner.from").value("09:30"))
        .andExpect(jsonPath("$.planner.to").value("17:00"))
        .andExpect(jsonPath("$.planner.open").value(true));

    when(accessStatusService.status())
        .thenReturn(
            new GitHubAccessStatusService.Status(
                true, GitHubAccessStatusService.TokenState.UNVERIFIED));
    mockMvc
        .perform(get("/api/v1/admin/system/status"))
        .andExpect(jsonPath("$.credentialsConfigured").value(true))
        .andExpect(jsonPath("$.tokenState").value("UNVERIFIED"))
        .andExpect(jsonPath("$.githubTokenMasked").doesNotExist());

    when(accessStatusService.status())
        .thenReturn(
            new GitHubAccessStatusService.Status(
                true, GitHubAccessStatusService.TokenState.ORCHESTRATION_DISABLED));
    mockMvc
        .perform(get("/api/v1/admin/system/status"))
        .andExpect(jsonPath("$.tokenState").value("ORCHESTRATION_DISABLED"));

    when(accessStatusService.status())
        .thenReturn(
            new GitHubAccessStatusService.Status(
                true, GitHubAccessStatusService.TokenState.COLLECTOR_UNAVAILABLE));
    mockMvc
        .perform(get("/api/v1/admin/system/status"))
        .andExpect(jsonPath("$.tokenState").value("COLLECTOR_UNAVAILABLE"));
  }
}
