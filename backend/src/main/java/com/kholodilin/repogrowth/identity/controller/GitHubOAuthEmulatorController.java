package com.kholodilin.repogrowth.identity.controller;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore.GitHubEmulatorUser;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthEmulatorService;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthEmulatorService.AuthorizeOutcome;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthEmulatorService.TokenError;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthEmulatorService.TokenOutcome;
import com.kholodilin.repogrowth.identity.util.GitHubOAuthAuthorizeRules;
import com.kholodilin.repogrowth.identity.util.GitHubOAuthEmulatorPages;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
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

/**
 * Mock GitHub OAuth endpoints used when {@code auth.github.mode=mock}. Browser authorize shows a
 * GitHub-styled username/password form backed by {@code demo_mock_login}; live mode uses real
 * GitHub and never loads this controller.
 */
@RequiredArgsConstructor
@Controller
@Profile("!cli")
@ConditionalOnProperty(name = "auth.provider", havingValue = "github")
@ConditionalOnProperty(name = "auth.github.mode", havingValue = "mock")
public class GitHubOAuthEmulatorController {

  private final GitHubOAuthRuntime githubOAuth;
  private final GitHubOAuthEmulatorService emulator;
  private final GitHubOAuthAccessTokenStore tokenStore;

  @GetMapping("/mock/github/login/oauth/authorize")
  public ResponseEntity<String> authorize(
      @RequestParam(value = "client_id", required = false) String clientId,
      @RequestParam(value = "redirect_uri", required = false) String redirectUri,
      @RequestParam(value = "state", required = false) String state,
      @RequestParam(value = "response_type", required = false) String responseType,
      @RequestParam(value = "code_challenge", required = false) String codeChallenge,
      @RequestParam(value = "code_challenge_method", required = false) String codeChallengeMethod,
      @RequestParam(value = "error", required = false) String error) {
    if (!githubOAuth.mockMode()) {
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
      return redirectDenied(redirectUri, state);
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
    if (!githubOAuth.mockMode()) {
      return ResponseEntity.notFound().build();
    }
    AuthorizeOutcome outcome =
        emulator.submitAuthorize(
            clientId,
            redirectUri,
            state,
            responseType,
            codeChallenge,
            codeChallengeMethod,
            login,
            password,
            cancel);
    return switch (outcome) {
      case AuthorizeOutcome.InvalidRequest invalid ->
          ResponseEntity.badRequest()
              .contentType(MediaType.TEXT_HTML)
              .body(GitHubOAuthEmulatorPages.errorPage(invalid.message()));
      case AuthorizeOutcome.Denied denied -> redirectDenied(redirectUri, state);
      case AuthorizeOutcome.BadCredentials bad ->
          ResponseEntity.status(HttpStatus.UNAUTHORIZED)
              .contentType(MediaType.TEXT_HTML)
              .body(
                  GitHubOAuthEmulatorPages.loginFormPage(
                      clientId,
                      redirectUri,
                      state,
                      responseType,
                      codeChallenge,
                      codeChallengeMethod,
                      bad.username(),
                      "Incorrect username or password."));
      case AuthorizeOutcome.CodeIssued issued ->
          ResponseEntity.status(HttpStatus.FOUND)
              .location(
                  UriComponentsBuilder.fromUriString(redirectUri)
                      .queryParam("code", issued.code())
                      .queryParam("state", state)
                      .build()
                      .encode()
                      .toUri())
              .build();
    };
  }

  @PostMapping(
      path = "/mock/github/login/oauth/access_token",
      consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
  @ResponseBody
  public ResponseEntity<Map<String, Object>> accessTokenForm(
      @RequestParam MultiValueMap<String, String> form) {
    return exchange(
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
    return exchange(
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
    if (!githubOAuth.mockMode()) {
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

  private ResponseEntity<Map<String, Object>> exchange(
      String clientId, String clientSecret, String code, String redirectUri, String codeVerifier) {
    if (!githubOAuth.mockMode()) {
      return ResponseEntity.notFound().build();
    }
    TokenOutcome outcome =
        emulator.exchangeToken(clientId, clientSecret, code, redirectUri, codeVerifier);
    if (outcome instanceof TokenOutcome.Rejected rejected) {
      TokenError error = rejected.error();
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("error", error.error());
      body.put("error_description", error.description());
      return ResponseEntity.status(
              error.unauthorized() ? HttpStatus.UNAUTHORIZED : HttpStatus.BAD_REQUEST)
          .body(body);
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("access_token", ((TokenOutcome.Issued) outcome).accessToken());
    body.put("token_type", "bearer");
    body.put("scope", GitHubOAuthEmulatorService.TOKEN_SCOPE);
    return ResponseEntity.ok(body);
  }

  private static ResponseEntity<String> redirectDenied(String redirectUri, String state) {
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
