package com.kholodilin.repogrowth.identity.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.identity.config.AuthProperties;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.LinkedMultiValueMap;

@ExtendWith(MockitoExtension.class)
class GitHubOAuthEmulatorControllerTest {

  @Mock MockUserCatalog catalog;

  Clock clock;
  GitHubOAuthCodeStore codeStore;
  GitHubOAuthAccessTokenStore tokenStore;
  AuthProperties properties;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    codeStore = new GitHubOAuthCodeStore(clock, Duration.ofMinutes(10));
    tokenStore = new GitHubOAuthAccessTokenStore();
    properties =
        new AuthProperties(
            "github",
            false,
            null,
            null,
            null,
            null,
            new AuthProperties.GitHub(
                "mock",
                "rgm-client",
                "rgm-secret",
                "http://localhost:8080/login/oauth2/code/github",
                null,
                null,
                null));
    mockMvc =
        standaloneSetup(
                new GitHubOAuthEmulatorController(properties, catalog, codeStore, tokenStore))
            .build();
  }

  @Test
  void authorizeRendersPickerAndIssuesCode() throws Exception {
    MockUserDefinition admin =
        new MockUserDefinition(
            "admin",
            "admin",
            "Mock Admin",
            true,
            99_000_002L,
            "admin",
            new LegacyIdentity("mock", "admin"));
    MockUserDefinition blocked =
        new MockUserDefinition(
            "blocked", "blocked", "Blocked", false, 99_000_004L, "blocked", null);
    when(catalog.all()).thenReturn(List.of(admin, blocked));
    when(catalog.find("admin")).thenReturn(Optional.of(admin));

    MvcResult picker =
        mockMvc
            .perform(
                get("/mock/github/login/oauth/authorize")
                    .param("client_id", "rgm-client")
                    .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                    .param("state", "xyz")
                    .param("response_type", "code")
                    .param("code_challenge", "challenge")
                    .param("code_challenge_method", "S256"))
            .andExpect(status().isOk())
            .andReturn();
    String html = picker.getResponse().getContentAsString();
    assertThat(html).contains("Mock Admin");
    assertThat(html).contains("login=admin");
    assertThat(html).contains("Cancel");
    assertThat(html).contains("disabled");

    mockMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", "xyz")
                .param("response_type", "code")
                .param("login", "admin")
                .param("code_challenge", pkceChallenge("verifier-value"))
                .param("code_challenge_method", "S256"))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(
                    "Location",
                    org.hamcrest.Matchers.containsString(
                        "http://localhost:8080/login/oauth2/code/github?code=")))
        .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("state=xyz")));
  }

  @Test
  void cancelRedirectsWithAccessDenied() throws Exception {
    mockMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", "s1")
                .param("response_type", "code")
                .param("error", "access_denied"))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(
                    "Location",
                    "http://localhost:8080/login/oauth2/code/github?error=access_denied&state=s1"));
  }

  @Test
  void tokenExchangeAndUserEndpoint() throws Exception {
    String verifier = "pkce-verifier-1234567890";
    String challenge = pkceChallenge(verifier);
    String code =
        codeStore.issue(
            "rgm-client",
            "http://localhost:8080/login/oauth2/code/github",
            99_000_002L,
            "admin",
            "Mock Admin",
            challenge,
            "S256");

    LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("client_id", "rgm-client");
    form.add("client_secret", "rgm-secret");
    form.add("code", code);
    form.add("redirect_uri", "http://localhost:8080/login/oauth2/code/github");
    form.add("code_verifier", verifier);

    MvcResult tokenResult =
        mockMvc
            .perform(
                post("/mock/github/login/oauth/access_token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .params(form))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token_type").value("bearer"))
            .andExpect(jsonPath("$.scope").value("read:user"))
            .andExpect(jsonPath("$.access_token").value(org.hamcrest.Matchers.startsWith("gho_")))
            .andReturn();
    String body = tokenResult.getResponse().getContentAsString();
    String accessToken = body.replaceAll("(?s).*\"access_token\"\\s*:\\s*\"([^\"]+)\".*", "$1");
    assertThat(accessToken).startsWith("gho_");

    mockMvc
        .perform(
            post("/mock/github/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .params(form))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("bad_verification_code"));

    mockMvc
        .perform(get("/mock/github/user").header("Authorization", "Bearer " + accessToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(99_000_002))
        .andExpect(jsonPath("$.login").value("admin"))
        .andExpect(jsonPath("$.name").value("Mock Admin"))
        .andExpect(jsonPath("$.type").value("User"));

    mockMvc
        .perform(get("/mock/github/user").header("Authorization", "Bearer missing"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void jsonTokenBodyAndPkceFailure() throws Exception {
    String code =
        codeStore.issue(
            "rgm-client",
            "http://localhost:8080/login/oauth2/code/github",
            1L,
            "user",
            "User",
            pkceChallenge("good-verifier"),
            "S256");
    mockMvc
        .perform(
            post("/mock/github/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"client_id":"rgm-client","client_secret":"rgm-secret","code":"%s",
                     "redirect_uri":"http://localhost:8080/login/oauth2/code/github",
                     "code_verifier":"wrong"}
                    """
                        .formatted(code)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("invalid_grant"));
  }

  @Test
  void liveModeReturnsNotFound() throws Exception {
    AuthProperties live =
        new AuthProperties(
            "github",
            false,
            null,
            null,
            null,
            null,
            new AuthProperties.GitHub("live", "c", "s", null, null, null, null));
    MockMvc liveMvc =
        standaloneSetup(new GitHubOAuthEmulatorController(live, catalog, codeStore, tokenStore))
            .build();
    liveMvc.perform(get("/mock/github/user")).andExpect(status().isNotFound());
  }

  @Test
  void modeParse() {
    assertThat(GitHubOAuthMode.parse("MOCK")).isEqualTo(GitHubOAuthMode.MOCK);
    assertThat(GitHubOAuthMode.parse("live")).isEqualTo(GitHubOAuthMode.LIVE);
  }

  private static String pkceChallenge(String verifier) throws Exception {
    byte[] digest =
        MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
    return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
  }
}
