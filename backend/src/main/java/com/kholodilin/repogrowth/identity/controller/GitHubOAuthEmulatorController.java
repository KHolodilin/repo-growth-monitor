package com.kholodilin.repogrowth.identity.controller;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore.GitHubEmulatorUser;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.util.UriComponentsBuilder;
import com.kholodilin.repogrowth.identity.util.GitHubOAuthTokenExchange;
import com.kholodilin.repogrowth.identity.util.GitHubOAuthEmulatorPages;
import com.kholodilin.repogrowth.identity.util.GitHubOAuthAuthorizeRules;
import com.kholodilin.repogrowth.identity.util.GitHubOAuthAuthorizeSubmit;

/**
 * Mock GitHub OAuth endpoints used when {@code auth.github.mode=mock}. Browser authorize shows a
 * GitHub-styled username/password form backed by {@code demo_mock_login}; live mode uses real
 * GitHub and never loads this controller.
 */
@Controller
@Profile("!cli")
@ConditionalOnProperty(name = "auth.provider", havingValue = "github")
@ConditionalOnProperty(name = "auth.github.mode", havingValue = "mock")
public class GitHubOAuthEmulatorController {

  private final GitHubOAuthRuntime githubOAuth;
  private final MockUserCatalog catalog;
  private final GitHubOAuthCodeStore codeStore;
  private final GitHubOAuthAccessTokenStore tokenStore;
  private final boolean mockEnabled;

  public GitHubOAuthEmulatorController(
      GitHubOAuthRuntime githubOAuth,
      MockUserCatalog catalog,
      GitHubOAuthCodeStore codeStore,
      GitHubOAuthAccessTokenStore tokenStore) {
    this.githubOAuth = githubOAuth;
    this.catalog = catalog;
    this.codeStore = codeStore;
    this.tokenStore = tokenStore;
    this.mockEnabled = githubOAuth.mockMode();
  }

  @GetMapping("/mock/github/login/oauth/authorize")
  public ResponseEntity<String> authorize(
      @RequestParam(value = "client_id", required = false) String clientId,
      @RequestParam(value = "redirect_uri", required = false) String redirectUri,
      @RequestParam(value = "state", required = false) String state,
      @RequestParam(value = "response_type", required = false) String responseType,
      @RequestParam(value = "code_challenge", required = false) String codeChallenge,
      @RequestParam(value = "code_challenge_method", required = false) String codeChallengeMethod,
      @RequestParam(value = "error", required = false) String error) {
    if (!mockEnabled) {
      return ResponseEntity.notFound().build();
    }
    String validationError =
        GitHubOAuthAuthorizeRules.validate(
            githubOAuth, clientId, redirectUri, state, responseType, codeChallengeMethod);
    if (validationError != null) {
      return ResponseEntity.badRequest()
          .contentType(MediaType.TEXT_HTML)
          .body(GitHubOAuthEmulatorPages.errorPage(validationError));
    }
    if ("access_denied".equals(error)) {
      return ResponseEntity.status(HttpStatus.FOUND)
          .location(
              UriComponentsBuilder.fromUriString(redirectUri)
                  .queryParam("error", "access_denied")
                  .queryParam("state", state)
                  .build()
                  .encode()
                  .toUri())
          .build();
    }
    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_HTML)
        .body(
            GitHubOAuthEmulatorPages.loginFormPage(
                clientId,
                redirectUri,
                state,
                responseType,
                codeChallenge,
                codeChallengeMethod,
                null,
                null));
  }

  @PostMapping(
      path = "/mock/github/login/oauth/authorize",
      consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
  public ResponseEntity<String> authorizeSubmit(
      @RequestParam(value = "client_id", required = false) String clientId,
      @RequestParam(value = "redirect_uri", required = false) String redirectUri,
      @RequestParam(value = "state", required = false) String state,
      @RequestParam(value = "response_type", required = false) String responseType,
      @RequestParam(value = "code_challenge", required = false) String codeChallenge,
      @RequestParam(value = "code_challenge_method", required = false) String codeChallengeMethod,
      @RequestParam(value = "login", required = false) String login,
      @RequestParam(value = "password", required = false) String password,
      @RequestParam(value = "cancel", required = false) String cancel) {
    return GitHubOAuthAuthorizeSubmit.submit(
        mockEnabled,
        githubOAuth,
        catalog,
        codeStore,
        clientId,
        redirectUri,
        state,
        responseType,
        codeChallenge,
        codeChallengeMethod,
        login,
        password,
        cancel);
  }

  @PostMapping(
      path = "/mock/github/login/oauth/access_token",
      consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
  @ResponseBody
  public ResponseEntity<Map<String, Object>> accessTokenForm(
      @RequestParam MultiValueMap<String, String> form) {
    return GitHubOAuthTokenExchange.exchange(
        mockEnabled,
        githubOAuth,
        codeStore,
        tokenStore,
        first(form, "client_id"),
        first(form, "client_secret"),
        first(form, "code"),
        first(form, "redirect_uri"),
        first(form, "code_verifier"));
  }

  @PostMapping(
      path = "/mock/github/login/oauth/access_token",
      consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseBody
  public ResponseEntity<Map<String, Object>> accessTokenJson(
      @RequestBody(required = false) Map<String, Object> json) {
    Map<String, Object> body = json == null ? Map.of() : json;
    return GitHubOAuthTokenExchange.exchange(
        mockEnabled,
        githubOAuth,
        codeStore,
        tokenStore,
        stringVal(body.get("client_id")),
        stringVal(body.get("client_secret")),
        stringVal(body.get("code")),
        stringVal(body.get("redirect_uri")),
        stringVal(body.get("code_verifier")));
  }

  @GetMapping("/mock/github/user")
  @ResponseBody
  public ResponseEntity<?> user(
      @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
    if (!mockEnabled) {
      return ResponseEntity.notFound().build();
    }
    String token = bearerToken(authorization);
    GitHubEmulatorUser profile = tokenStore.find(token).orElse(null);
    if (profile == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
          .body(Map.of("message", "Bad credentials"));
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("id", profile.id());
    body.put("login", profile.login());
    body.put("name", profile.name());
    body.put("type", profile.type());
    return ResponseEntity.ok(body);
  }

  private static String first(MultiValueMap<String, String> form, String key) {
    return form == null ? null : form.getFirst(key);
  }

  private static String stringVal(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  private static String bearerToken(String authorization) {
    if (authorization == null || authorization.isBlank()) {
      return null;
    }
    String trimmed = authorization.trim();
    if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
      return trimmed.substring(7).trim();
    }
    return null;
  }
}
