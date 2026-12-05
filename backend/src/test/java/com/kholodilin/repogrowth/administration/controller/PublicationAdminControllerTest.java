package com.kholodilin.repogrowth.administration.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.administration.model.PublicationAdminView;
import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import com.kholodilin.repogrowth.administration.service.OperatorAccess;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.common.api.AppHttpHeaders;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

class PublicationAdminControllerTest {

  PublicationService policy;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    policy = mock(PublicationService.class);
    OperatorAccess operator = mock(OperatorAccess.class);
    when(operator.userId("admin")).thenReturn(7L);
    mockMvc =
        standaloneSetup(new PublicationAdminController(policy, operator))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void getReturnsAdminPublicationPayload() throws Exception {
    when(policy.adminPublication(13L)).thenReturn(view());
    mockMvc
        .perform(get("/api/v1/admin/repositories/13/publication"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.repositoryId").value(13))
        .andExpect(jsonPath("$.configured.dashboard").value(true));
  }

  @Test
  void impactReturnsTypedPreview() throws Exception {
    PublicationPolicy proposed = policy();
    when(policy.adminPublication(13L)).thenReturn(view());
    when(policy.impact(13L, 2L, proposed, 3L))
        .thenReturn(new PublicationService.PublicationImpact(proposed, 3L, List.of(), "fp"));
    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/publication/impact")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"configured":{"dashboard":true,"traffic":true,"stats":true,
                    "search":true,"topics":true,"growthEvents":true},"expectedRevision":3}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fingerprint").value("fp"));
    verify(policy).impact(13L, 2L, proposed, 3L);
  }

  @Test
  void publishAppliesConfirmedImpact() throws Exception {
    when(policy.adminPublication(13L)).thenReturn(view());
    when(policy.apply(13L, policy(), 3L, "fp", List.of(), 7L, 2L, "req-1"))
        .thenReturn(new PublicationService.PublicationApplyResult(view(), List.of()));
    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AppHttpHeaders.REQUEST_ID, "req-1")
                .content(
                    """
                    {"configured":{"dashboard":true,"traffic":true,"stats":true,
                    "search":true,"topics":true,"growthEvents":true},"expectedRevision":3,
                    "impactFingerprint":"fp","confirmedBadges":[]}
                    """)
                .principal(auth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.publication.repositoryId").value(13));
  }

  private static PublicationPolicy policy() {
    return new PublicationPolicy(true, true, true, true, true, true);
  }

  private static PublicationAdminView view() {
    return new PublicationAdminView(
        13L,
        2L,
        "/acme/demo",
        3L,
        policy(),
        policy(),
        "PUBLIC",
        java.time.Instant.parse("2026-12-05T00:00:00Z"),
        true,
        List.of(),
        List.of(PublicationAdminView.AllowedAction.UPDATE));
  }

  private static UsernamePasswordAuthenticationToken auth() {
    return new UsernamePasswordAuthenticationToken("admin", null, List.of());
  }
}
