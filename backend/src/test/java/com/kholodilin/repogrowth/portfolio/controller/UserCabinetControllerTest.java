package com.kholodilin.repogrowth.portfolio.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.DashboardState;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.DashboardSummary;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.Highlights;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PartialData;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.PortfolioStats;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.StarsMetric;
import com.kholodilin.repogrowth.portfolio.service.UserCabinetService;
import com.kholodilin.repogrowth.portfolio.service.UserCabinetService.MembershipRepositoryResponse;
import com.kholodilin.repogrowth.portfolio.service.UserCabinetService.RefreshResponse;
import com.kholodilin.repogrowth.traffic.model.MetricValue;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

class UserCabinetControllerTest {

  UserCabinetService cabinet;
  OwnerAccessPolicy ownerAccess;
  MockMvc mockMvc;
  AppUser user =
      new AppUser(
          9L,
          "github-mock",
          "1009",
          "Newcomer",
          true,
          Instant.parse("2026-01-01T00:00:00Z"),
          Instant.parse("2026-01-01T00:00:00Z"),
          Instant.parse("2026-01-01T00:00:00Z"),
          List.of(AppRole.USER));

  @BeforeEach
  void setUp() {
    cabinet = mock(UserCabinetService.class);
    ownerAccess = mock(OwnerAccessPolicy.class);
    when(ownerAccess.requireAuthenticated(any())).thenReturn(user);
    mockMvc = standaloneSetup(new UserCabinetController(cabinet, ownerAccess)).build();
  }

  @Test
  void repositoriesRefreshTrackingAndDashboard() throws Exception {
    UsernamePasswordAuthenticationToken principal =
        UsernamePasswordAuthenticationToken.authenticated("u", null, List.of());
    when(cabinet.listRepositories(user))
        .thenReturn(
            List.of(
                new MembershipRepositoryResponse(
                    1L, 11L, "acme/demo", "PRIVATE", false, true)));

    mockMvc
        .perform(get("/api/v1/me/repositories").principal(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].fullName").value("acme/demo"));

    when(cabinet.refresh(user)).thenReturn(new RefreshResponse(false, "user-9"));
    mockMvc
        .perform(post("/api/v1/me/repositories/refresh").principal(principal))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.credentialRef").value("user-9"));

    when(cabinet.setTracking(user, 1L, true))
        .thenReturn(
            new MembershipRepositoryResponse(1L, 11L, "acme/demo", "PRIVATE", true, true));
    mockMvc
        .perform(
            put("/api/v1/me/repositories/1/tracking")
                .principal(principal)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trackingEnabled").value(true));

    MetricValue zero = new MetricValue(0L, null);
    LocalDate day = LocalDate.of(2026, 12, 3);
    when(cabinet.dashboard(eq(user), eq("7d")))
        .thenReturn(
            new DashboardResponse(
                "7d",
                day.minusDays(6),
                day,
                Instant.parse("2026-12-03T12:00:00Z"),
                DashboardState.NO_REPOSITORIES,
                new PartialData(false, null),
                null,
                null,
                new DashboardSummary(0, zero, zero, zero, new StarsMetric(0L, null)),
                List.of(),
                List.of(),
                Highlights.none(),
                PortfolioStats.empty()));
    mockMvc
        .perform(get("/api/v1/me/dashboard").param("period", "7d").principal(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.period").value("7d"));
  }
}
