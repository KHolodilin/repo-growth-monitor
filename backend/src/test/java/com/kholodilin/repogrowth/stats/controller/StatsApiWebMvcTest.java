package com.kholodilin.repogrowth.stats.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.model.kpi.KpiScope;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.ResourceAccessPolicy;
import com.kholodilin.repogrowth.stats.service.AdminStatsHistoryService;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.support.WebMvcKpiFixtures;
import com.kholodilin.repogrowth.support.WebMvcTestSecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = StatsController.class)
@Import(WebMvcTestSecurityConfig.class)
class StatsApiWebMvcTest {

  @Autowired MockMvc mockMvc;
  @MockitoBean StatsReadService statsReadService;
  @MockitoBean PublicationService publicationService;
  @MockitoBean CurrentUserAccess currentUserAccess;
  @MockitoBean AdminStatsHistoryService adminStatsHistoryService;
  @MockitoBean ResourceAccessPolicy resourceAccessPolicy;
  @MockitoBean RepositoryService repositoryService;

  @BeforeEach
  void stubs() {
    Instant now = Instant.parse("2026-09-23T06:00:00Z");
    Repository repository =
        new Repository(
            13L,
            99L,
            1L,
            "outbox",
            "acme/outbox",
            "desc",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            21,
            0,
            16,
            1,
            7,
            true,
            now,
            now,
            now,
            now,
            null,
            null,
            now,
            now);
    doNothing()
        .when(resourceAccessPolicy)
        .requireReadable(anyLong(), any(PublicationService.Module.class));
    when(resourceAccessPolicy.filterReadable(any(), any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(statsReadService.ownerKpi(anyLong(), any(), anyString()))
        .thenReturn(WebMvcKpiFixtures.stats(KpiScope.OWNER, "1"));
    when(statsReadService.repositoryKpi(anyLong(), anyString()))
        .thenReturn(WebMvcKpiFixtures.stats(KpiScope.REPOSITORY, "13"));
    when(statsReadService.ownerHistoryResponse(anyLong(), any(), anyString()))
        .thenReturn(
            new StatsReadService.StatsHistoryResponse(
                KpiScope.OWNER,
                "1",
                com.kholodilin.repogrowth.common.model.period.Period.D7,
                WebMvcKpiFixtures.range(),
                new StatsReadService.StatsTotals(null, null, null, null),
                List.of()));
    when(adminStatsHistoryService.statsHistory(eq(13L), anyString()))
        .thenReturn(
            new AdminStatsHistoryService.RepositoryStatsHistory(13L, "7d", null, List.of()));
    when(repositoryService.list(false)).thenReturn(List.of(repository));
    when(repositoryService.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "acme", OwnerType.USER, null, "https://github.com/acme", now, now));
  }

  @Test
  void statsKpiAndHistoryReturnTypedBodies() throws Exception {
    mockMvc
        .perform(get("/api/v1/owners/1/stats/kpi"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scope").value("OWNER"))
        .andExpect(jsonPath("$.metrics.stars.value").value(20));
    mockMvc
        .perform(get("/api/v1/repositories/13/stats/kpi"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scopeId").value("13"));
    mockMvc.perform(get("/api/v1/owners/1/stats-history")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/repositories/13/stats-history")).andExpect(status().isOk());
    verify(adminStatsHistoryService).statsHistory(13L, "7d");
  }

  @Test
  void ownerStatsKpiNotFoundWhenNoReadableRepositories() throws Exception {
    when(resourceAccessPolicy.filterReadable(any(), any())).thenReturn(List.of());
    mockMvc
        .perform(get("/api/v1/owners/1/stats/kpi"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }
}
