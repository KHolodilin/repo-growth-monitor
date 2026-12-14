package com.kholodilin.repogrowth.credentials.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.credentials.controller.UserGitHubAccessController.AddTokenRequest;
import com.kholodilin.repogrowth.credentials.controller.UserGitHubAccessController.ReplaceTokenRequest;
import com.kholodilin.repogrowth.credentials.model.UserGitHubAccessModels.CheckResponse;
import com.kholodilin.repogrowth.credentials.model.UserGitHubAccessModels.ConnectionResponse;
import com.kholodilin.repogrowth.credentials.service.UserGitHubAccessService;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

class UserGitHubAccessControllerTest {

  UserGitHubAccessService access;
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
    access = mock(UserGitHubAccessService.class);
    ownerAccess = mock(OwnerAccessPolicy.class);
    when(ownerAccess.requireAuthenticated(any())).thenReturn(user);
    mockMvc = standaloneSetup(new UserGitHubAccessController(access, ownerAccess)).build();
  }

  @Test
  void tokenRequestToStringNeverLeaksSecrets() {
    AddTokenRequest add =
        new AddTokenRequest(
            "personal", "desc", "ghp_super_secret_token", Instant.parse("2027-01-01T00:00:00Z"));
    ReplaceTokenRequest replace =
        new ReplaceTokenRequest(
            "ghp_replacement_secret", Instant.parse("2027-02-01T00:00:00Z"), 3L);

    assertThat(add.toString()).isEqualTo("AddTokenRequest[REDACTED]");
    assertThat(replace.toString()).isEqualTo("ReplaceTokenRequest[REDACTED]");
    assertThat(add.toString()).doesNotContain("ghp_");
    assertThat(replace.toString()).doesNotContain("ghp_");
  }

  @Test
  void getAddReplaceDeleteAndChecks() throws Exception {
    when(access.getConnection(user)).thenReturn(new ConnectionResponse(false, null));
    UsernamePasswordAuthenticationToken principal =
        UsernamePasswordAuthenticationToken.authenticated("u", null, List.of());

    mockMvc
        .perform(get("/api/v1/me/github-access").principal(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.configured").value(false));

    when(access.addToken(eq(user), eq("n"), eq("d"), eq("ghp_x"), any()))
        .thenReturn(new ConnectionResponse(true, null));
    mockMvc
        .perform(
            post("/api/v1/me/github-access/token")
                .principal(principal)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"name":"n","description":"d","token":"ghp_x","expiresAt":"2027-01-01T00:00:00Z"}
                    """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.configured").value(true));

    when(access.replaceToken(eq(user), eq("ghp_y"), any(), eq(1L)))
        .thenReturn(new ConnectionResponse(true, null));
    mockMvc
        .perform(
            put("/api/v1/me/github-access/token")
                .principal(principal)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"token":"ghp_y","expiresAt":"2027-02-01T00:00:00Z","expectedVersion":1}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.configured").value(true));

    mockMvc
        .perform(delete("/api/v1/me/github-access/token").principal(principal))
        .andExpect(status().isNoContent());
    verify(access).deleteToken(user);

    UUID checkId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    when(access.startCheck(user))
        .thenReturn(new CheckResponse(checkId, 1L, "PENDING", null, null, null, false));
    mockMvc
        .perform(post("/api/v1/me/github-access/checks").principal(principal))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.state").value("PENDING"));

    when(access.getCheck(user, checkId))
        .thenReturn(
            new CheckResponse(
                checkId, 1L, "SUCCESS", Instant.parse("2026-12-03T12:00:00Z"), "OK", "ok", false));
    mockMvc
        .perform(get("/api/v1/me/github-access/checks/" + checkId).principal(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("SUCCESS"));
  }
}
