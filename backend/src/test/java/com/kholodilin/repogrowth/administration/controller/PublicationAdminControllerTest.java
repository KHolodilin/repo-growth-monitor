package com.kholodilin.repogrowth.administration.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.administration.service.OperatorAccess;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.common.api.AppHttpHeaders;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

class PublicationAdminControllerTest {

  PublicationService policy;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    policy = mock(PublicationService.class);
    OperatorAccess operator = mock(OperatorAccess.class);
    when(operator.userId("admin")).thenReturn(7L);
    mockMvc =
        standaloneSetup(
                new PublicationAdminController(policy, operator, JsonMapper.builder().build()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void getReturnsAdminPublicationPayload() throws Exception {
    when(policy.adminPublication(13L)).thenReturn(Map.of("public_dashboard_enabled", true));
    mockMvc
        .perform(get("/api/v1/admin/repositories/13/publication"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.public_dashboard_enabled").value(true));
  }

  @Test
  void publishRequiresEnabledAndAudits() throws Exception {
    Map<String, Object> before = flags(false, false, false, false, false);
    Map<String, Object> after = flags(true, true, false, true, false);
    when(policy.adminPublication(13L)).thenReturn(before, after);
    doNothing().when(policy).lockRepository(13L);
    doNothing().when(policy).publish(eq(13L), any(PublicationService.Policy.class));
    doNothing()
        .when(policy)
        .audit(anyLong(), anyString(), anyLong(), anyString(), anyString(), any());

    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"enabled\":true,\"traffic\":true,\"referrers\":null,\"paths\":true,\"topics\":null}")
                .principal(auth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.public_dashboard_enabled").value(true));

    verify(policy).publish(13L, new PublicationService.Policy(true, true, false, true, false));
    verify(policy).audit(eq(7L), eq("REPOSITORY"), eq(13L), anyString(), anyString(), isNull());
  }

  @Test
  void publishRejectsMissingEnabled() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"traffic\":true}")
                .principal(auth()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void queryPublicationHappyPathAndGuards() throws Exception {
    Map<String, Object> before = new LinkedHashMap<>();
    before.put("repository_id", 13L);
    before.put("public_enabled", false);
    when(policy.lockSearchQuery(55L)).thenReturn(List.of(before));
    when(policy.eligible(13L)).thenReturn(true);
    doNothing().when(policy).setSearchQueryPublicEnabled(55L, true);
    doNothing()
        .when(policy)
        .audit(anyLong(), anyString(), anyLong(), anyString(), anyString(), anyString());

    mockMvc
        .perform(
            post("/api/v1/admin/search-queries/55/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AppHttpHeaders.REQUEST_ID, "req-1")
                .content("{\"enabled\":true}")
                .principal(auth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.public_enabled").value(true));

    verify(policy).audit(eq(7L), eq("QUERY"), eq(55L), anyString(), anyString(), eq("req-1"));

    mockMvc
        .perform(
            post("/api/v1/admin/search-queries/55/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .principal(auth()))
        .andExpect(status().isBadRequest());

    when(policy.lockSearchQuery(56L)).thenReturn(List.of());
    mockMvc
        .perform(
            post("/api/v1/admin/search-queries/56/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}")
                .principal(auth()))
        .andExpect(status().isNotFound());

    when(policy.lockSearchQuery(57L)).thenReturn(List.of(Map.of("repository_id", 13L)));
    when(policy.eligible(13L)).thenReturn(false);
    mockMvc
        .perform(
            post("/api/v1/admin/search-queries/57/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}")
                .principal(auth()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void auditRejectsOverlongRequestId() throws Exception {
    when(policy.adminPublication(13L)).thenReturn(flags(false, false, false, false, false));
    doNothing().when(policy).lockRepository(13L);
    doNothing().when(policy).publish(anyLong(), any(PublicationService.Policy.class));

    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AppHttpHeaders.REQUEST_ID, "x".repeat(129))
                .content("{\"enabled\":false}")
                .principal(auth()))
        .andExpect(status().isBadRequest());
  }

  private static Map<String, Object> flags(
      boolean dashboard, boolean traffic, boolean referrers, boolean paths, boolean topics) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("public_dashboard_enabled", dashboard);
    map.put("public_traffic_enabled", traffic);
    map.put("public_referrers_enabled", referrers);
    map.put("public_paths_enabled", paths);
    map.put("public_topics_enabled", topics);
    return map;
  }

  private static UsernamePasswordAuthenticationToken auth() {
    return new UsernamePasswordAuthenticationToken("admin", null, List.of());
  }
}
