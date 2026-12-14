package com.kholodilin.repogrowth.traffic.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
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
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.identity.security.ResourceAccessPolicy;
import com.kholodilin.repogrowth.support.WebMvcKpiFixtures;
import com.kholodilin.repogrowth.support.WebMvcTestSecurityConfig;
import com.kholodilin.repogrowth.traffic.service.AdminTrafficService;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = TrafficController.class)
@Import(WebMvcTestSecurityConfig.class)
class TrafficApiWebMvcTest {

  @Autowired MockMvc mockMvc;
  @MockitoBean TrafficReadService trafficReadService;
  @MockitoBean PublicationService publicationService;
  @MockitoBean CurrentUserAccess currentUserAccess;
  @MockitoBean AdminTrafficService adminTrafficService;
  @MockitoBean ResourceAccessPolicy resourceAccessPolicy;
  @MockitoBean OwnerAccessPolicy ownerAccessPolicy;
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
    when(trafficReadService.ownerKpi(anyLong(), any(), anyString()))
        .thenReturn(WebMvcKpiFixtures.traffic(KpiScope.OWNER, "1"));
    when(trafficReadService.repositoryKpi(anyLong(), anyString()))
        .thenReturn(WebMvcKpiFixtures.traffic(KpiScope.REPOSITORY, "13"));
    when(trafficReadService.ownerDailyHistory(anyLong(), any(), anyString()))
        .thenReturn(
            new TrafficReadService.DailyHistoryResponse(
                KpiScope.OWNER, "1", Period.D7, WebMvcKpiFixtures.range(), List.of(), null, null));
    when(trafficReadService.dailyHistory(anyLong(), anyString(), anyBoolean()))
        .thenReturn(
            new TrafficReadService.DailyHistoryResponse(
                KpiScope.REPOSITORY,
                "13",
                Period.D7,
                WebMvcKpiFixtures.range(),
                List.of(),
                null,
                null));
    when(trafficReadService.latestReferrers(anyLong()))
        .thenReturn(new TrafficReadService.SnapshotResponse("13", "REFERRERS", now, List.of()));
    when(trafficReadService.latestPaths(anyLong(), anyBoolean()))
        .thenReturn(new TrafficReadService.SnapshotResponse("13", "PATHS", now, List.of()));
    when(trafficReadService.referrerHistory(anyLong(), any(), any()))
        .thenReturn(
            new TrafficReadService.SnapshotHistoryResponse(
                "13",
                "REFERRERS",
                7,
                LocalDate.of(2026, 9, 17),
                LocalDate.of(2026, 9, 23),
                List.of(),
                List.of()));
    when(trafficReadService.pathHistory(anyLong(), any(), any(), anyBoolean()))
        .thenReturn(
            new TrafficReadService.SnapshotHistoryResponse(
                "13",
                "PATHS",
                7,
                LocalDate.of(2026, 9, 17),
                LocalDate.of(2026, 9, 23),
                List.of(),
                List.of()));
    when(adminTrafficService.snapshotHistory(eq(13L), any(), any(), any(), anyBoolean()))
        .thenReturn(
            new AdminTrafficService.SnapshotHistoryResponse(
                13L,
                "paths",
                14,
                LocalDate.of(2026, 9, 10),
                LocalDate.of(2026, 9, 23),
                List.of(),
                List.of()));
    when(repositoryService.list(false)).thenReturn(List.of(repository));
    when(repositoryService.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "acme", OwnerType.USER, null, "https://github.com/acme", now, now));
  }

  @Test
  void trafficKpiHistoryAndSnapshotsUseTypedBodies() throws Exception {
    mockMvc
        .perform(get("/api/v1/owners/1/traffic/kpi"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scope").value("OWNER"))
        .andExpect(jsonPath("$.metrics.views.value").value(10));
    mockMvc
        .perform(get("/api/v1/repositories/13/traffic/kpi"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scopeId").value("13"));
    mockMvc.perform(get("/api/v1/owners/1/traffic-history")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/repositories/13/traffic-history")).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/repositories/13/referrers"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.repositoryId").value("13"));
    mockMvc
        .perform(get("/api/v1/repositories/13/paths?includeServicePaths=true"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/repositories/13/referrer-history?period=7d"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/repositories/13/path-history?period=7d"))
        .andExpect(status().isOk());
    verify(trafficReadService).pathHistory(13L, "7d", null, false);

    mockMvc
        .perform(get("/api/v1/repositories/13/traffic/snapshot-history"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.repositoryId").value(13));
    mockMvc
        .perform(
            get(
                "/api/v1/repositories/13/traffic/snapshot-history?kind=paths&period=all&days=14&includeServicePaths=true"))
        .andExpect(status().isOk());
    verify(adminTrafficService).snapshotHistory(13L, "paths", "all", 14, true);
  }

  @Test
  void ownerTrafficKpiNotFoundWhenNoReadableRepositories() throws Exception {
    when(resourceAccessPolicy.filterReadable(any(), any())).thenReturn(List.of());
    mockMvc
        .perform(get("/api/v1/owners/1/traffic/kpi"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("Owner not found"));
  }
}
