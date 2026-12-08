package com.kholodilin.repogrowth.portfolio.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.ActiveCollection;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.DashboardState;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.DashboardSummary;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.Highlights;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PartialData;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PortfolioStats;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.StarsMetric;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService;
import com.kholodilin.repogrowth.support.WebMvcTestSecurityConfig;
import com.kholodilin.repogrowth.traffic.model.MetricValue;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PortfolioDashboardController.class)
@Import(WebMvcTestSecurityConfig.class)
class PortfolioApiWebMvcTest {

  @Autowired MockMvc mockMvc;
  @MockitoBean PortfolioDashboardService analyticsService;
  @MockitoBean PublicationService publicationService;
  @MockitoBean CurrentUserAccess currentUserAccess;
  @MockitoBean OwnerAccessPolicy ownerAccessPolicy;

  @BeforeEach
  void stubs() {
    when(currentUserAccess.canSeePrivateRepositories()).thenReturn(true);
    when(ownerAccessPolicy.administeredOwnerIds(any())).thenReturn(Set.of());
    DashboardResponse dashboard =
        new DashboardResponse(
            "7d",
            LocalDate.of(2026, 9, 17),
            LocalDate.of(2026, 9, 23),
            Instant.parse("2026-09-23T06:00:00Z"),
            DashboardState.READY,
            new PartialData(false, null),
            null,
            new ActiveCollection("IDLE", 0, 0),
            new DashboardSummary(
                1,
                new MetricValue(10L, null),
                new MetricValue(5L, null),
                new MetricValue(2L, null),
                new StarsMetric(20L, 1L)),
            List.of(),
            List.of(),
            Highlights.none(),
            PortfolioStats.empty());
    when(analyticsService.dashboard(anyString(), any(), anyBoolean(), any()))
        .thenReturn(new PortfolioDashboardService.ScopedDashboard(dashboard, Set.of()));
    when(analyticsService.portfolio(anyString(), anyBoolean()))
        .thenReturn(
            new PortfolioDashboardService.PortfolioSnapshot(1, 10L, 5L, 3L, 2L, 20L, List.of()));
  }

  @Test
  void dashboardAndPortfolioReturnTypedBodies() throws Exception {
    mockMvc
        .perform(get("/api/v1/dashboard"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.period").value("7d"))
        .andExpect(jsonPath("$.summary.repositories").value(1))
        .andExpect(jsonPath("$.summary.stars.total").value(20));
    mockMvc
        .perform(get("/api/v1/portfolio"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.repositories").value(1))
        .andExpect(jsonPath("$.stars").value(20));
  }
}
