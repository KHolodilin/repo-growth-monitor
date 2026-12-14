package com.kholodilin.repogrowth.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthMode;
import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthEmulatorService;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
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
  GitHubOAuthRuntime githubOAuth;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    codeStore = new GitHubOAuthCodeStore(clock, Duration.ofMinutes(10));
    tokenStore = new GitHubOAuthAccessTokenStore();
    githubOAuth =
        new GitHubOAuthRuntime(
            GitHubOAuthMode.MOCK,
            "rgm-client",
            "rgm-secret",
            "http://localhost:8080/login/oauth2/code/github");
    mockMvc = standaloneSetup(controller(githubOAuth)).build();
  }

  private GitHubOAuthEmulatorController controller(GitHubOAuthRuntime runtime) {
    return new GitHubOAuthEmulatorController(
        runtime,
        new GitHubOAuthEmulatorService(runtime, catalog, codeStore, tokenStore),
        tokenStore);
  }

  @Test
  void authorizeRendersLoginFormAndIssuesCode() throws Exception {
    MockUserDefinition admin =
        new MockUserDefinition(
            "admin",
            "admin",
            "Mock Admin",
            true,
            99_000_002L,
            "admin",
            new LegacyIdentity("mock", "admin"));
    when(catalog.find("admin")).thenReturn(Optional.of(admin));

    // Spring Security OAuth state is Base64 and commonly includes '=' padding.
    String oauthState = "qaiaXTt5sa9Q3Wt7akgb9Wm1VbgANBDsmxeoRI9TeIw=";

    MvcResult form =
        mockMvc
            .perform(
                get("/mock/github/login/oauth/authorize")
                    .param("client_id", "rgm-client")
                    .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                    .param("state", oauthState)
                    .param("response_type", "code")
                    .param("code_challenge", "challenge")
                    .param("code_challenge_method", "S256"))
            .andExpect(status().isOk())
            .andReturn();
    String html = form.getResponse().getContentAsString();
    assertThat(html).contains("Sign in to GitHub");
    assertThat(html).contains("name=\"login\"");
    assertThat(html).contains("name=\"password\"");
    assertThat(html).contains("type=\"password\"");
    assertThat(html).contains("name=\"state\" value=\"" + oauthState + "\"");
    assertThat(html).contains("background:#f6f8fa");
    assertThat(html).contains("background:#ffffff");
    assertThat(html).contains("background:#1f883d");
    assertThat(html).doesNotContain("background:#0d1117");
    assertThat(html).doesNotContain("background:#161b22");
    assertThat(html).doesNotContain("choose a user");
    assertThat(html).doesNotContain("login=admin");

    mockMvc
        .perform(
            post("/mock/github/login/oauth/authorize")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", oauthState)
                .param("response_type", "code")
                .param("login", "admin")
                .param("password", "admin")
                .param("code_challenge", pkceChallenge("verifier-value"))
                .param("code_challenge_method", "S256"))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(
                    "Location",
                    org.hamcrest.Matchers.containsString(
                        "http://localhost:8080/login/oauth2/code/github?code=")))
        .andExpect(
            header()
                .string(
                    "Location",
                    org.hamcrest.Matchers.containsString(
                        "state=qaiaXTt5sa9Q3Wt7akgb9Wm1VbgANBDsmxeoRI9TeIw%3D")));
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
    GitHubOAuthRuntime live = new GitHubOAuthRuntime(GitHubOAuthMode.LIVE, "c", "s", null);
    MockMvc liveMvc = standaloneSetup(controller(live)).build();
    liveMvc.perform(get("/mock/github/user")).andExpect(status().isNotFound());
    liveMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "c")
                .param("redirect_uri", "http://x")
                .param("state", "s")
                .param("response_type", "code"))
        .andExpect(status().isNotFound());
    liveMvc
        .perform(
            post("/mock/github/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("client_id", "c")
                .param("client_secret", "s")
                .param("code", "x"))
        .andExpect(status().isNotFound());
  }

  @Test
  void authorizeValidationErrorsAndDisabledLogin() throws Exception {
    mockMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "wrong")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", "s")
                .param("response_type", "code"))
        .andExpect(status().isBadRequest())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString()).contains("invalid client_id"));

    mockMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "rgm-client")
                .param("state", "s")
                .param("response_type", "code"))
        .andExpect(status().isBadRequest())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains("redirect_uri is required"));

    mockMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://evil.example/callback")
                .param("state", "s")
                .param("response_type", "code"))
        .andExpect(status().isBadRequest())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains("redirect_uri mismatch"));

    mockMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("response_type", "code"))
        .andExpect(status().isBadRequest())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString()).contains("state is required"));

    mockMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", "s")
                .param("response_type", "token"))
        .andExpect(status().isBadRequest())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains("response_type must be code"));

    mockMvc
        .perform(
            get("/mock/github/login/oauth/authorize")
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", "s")
                .param("response_type", "code")
                .param("code_challenge_method", "plain"))
        .andExpect(status().isBadRequest())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains("Only S256 code_challenge_method is supported"));

    when(catalog.find("ghost")).thenReturn(Optional.empty());
    mockMvc
        .perform(
            post("/mock/github/login/oauth/authorize")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", "s")
                .param("response_type", "code")
                .param("login", "ghost")
                .param("password", "nope"))
        .andExpect(status().isUnauthorized())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains("Incorrect username or password"));

    MockUserDefinition blocked =
        new MockUserDefinition(
            "blocked", "blocked", "Blocked", false, 99_000_004L, "blocked", null);
    when(catalog.find("blocked")).thenReturn(Optional.of(blocked));
    mockMvc
        .perform(
            post("/mock/github/login/oauth/authorize")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", "s")
                .param("response_type", "code")
                .param("login", "blocked")
                .param("password", "blocked"))
        .andExpect(status().isUnauthorized());

    mockMvc
        .perform(
            post("/mock/github/login/oauth/authorize")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("client_id", "rgm-client")
                .param("redirect_uri", "http://localhost:8080/login/oauth2/code/github")
                .param("state", "s")
                .param("response_type", "code")
                .param("cancel", "1"))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(
                    "Location",
                    "http://localhost:8080/login/oauth2/code/github?error=access_denied&state=s"));
  }

  @Test
  void tokenExchangeErrorBranchesAndBlankAuth() throws Exception {
    LinkedMultiValueMap<String, String> badClient = new LinkedMultiValueMap<>();
    badClient.add("client_id", "rgm-client");
    badClient.add("client_secret", "wrong");
    badClient.add("code", "x");
    mockMvc
        .perform(
            post("/mock/github/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .params(badClient))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("incorrect_client_credentials"));

    String code =
        codeStore.issue(
            "rgm-client",
            "http://localhost:8080/login/oauth2/code/github",
            1L,
            "user",
            "User",
            pkceChallenge("verifier"),
            "S256");
    LinkedMultiValueMap<String, String> mismatchRedirect = new LinkedMultiValueMap<>();
    mismatchRedirect.add("client_id", "rgm-client");
    mismatchRedirect.add("client_secret", "rgm-secret");
    mismatchRedirect.add("code", code);
    mismatchRedirect.add("redirect_uri", "http://other/callback");
    mismatchRedirect.add("code_verifier", "verifier");
    mockMvc
        .perform(
            post("/mock/github/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .params(mismatchRedirect))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("redirect_uri_mismatch"));

    String pkceCode =
        codeStore.issue(
            "rgm-client",
            "http://localhost:8080/login/oauth2/code/github",
            2L,
            "user2",
            "User2",
            pkceChallenge("need-verifier"),
            "S256");
    LinkedMultiValueMap<String, String> missingVerifier = new LinkedMultiValueMap<>();
    missingVerifier.add("client_id", "rgm-client");
    missingVerifier.add("client_secret", "rgm-secret");
    missingVerifier.add("code", pkceCode);
    missingVerifier.add("redirect_uri", "http://localhost:8080/login/oauth2/code/github");
    mockMvc
        .perform(
            post("/mock/github/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .params(missingVerifier))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("invalid_grant"));

    mockMvc
        .perform(
            post("/mock/github/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("null"))
        .andExpect(status().isUnauthorized());

    mockMvc.perform(get("/mock/github/user")).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get("/mock/github/user").header("Authorization", "Token nope"))
        .andExpect(status().isUnauthorized());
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
