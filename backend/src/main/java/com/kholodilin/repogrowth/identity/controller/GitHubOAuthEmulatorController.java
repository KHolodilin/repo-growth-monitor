package com.kholodilin.repogrowth.identity.controller;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore.GitHubEmulatorUser;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore.IssuedCode;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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

@Controller
@Profile("!cli")
@ConditionalOnProperty(name = "auth.provider", havingValue = "github")
@ConditionalOnProperty(name = "auth.github.mode", havingValue = "mock")
public class GitHubOAuthEmulatorController {

  private static final String SCOPE = "read:user";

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
      @RequestParam(value = "login", required = false) String login,
      @RequestParam(value = "error", required = false) String error) {
    if (!mockEnabled) {
      return ResponseEntity.notFound().build();
    }
    String validationError =
        validateAuthorize(clientId, redirectUri, state, responseType, codeChallengeMethod);
    if (validationError != null) {
      return ResponseEntity.badRequest()
          .contentType(MediaType.TEXT_HTML)
          .body(errorPage(validationError));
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

    if (login != null && !login.isBlank()) {
      MockUserDefinition user = catalog.find(login.trim()).orElse(null);
      if (user == null || !user.enabled()) {
        return ResponseEntity.badRequest()
            .contentType(MediaType.TEXT_HTML)
            .body(errorPage("Unknown or disabled mock user"));
      }
      String method =
          codeChallengeMethod == null || codeChallengeMethod.isBlank()
              ? null
              : codeChallengeMethod.trim().toUpperCase(Locale.ROOT);
      String code =
          codeStore.issue(
              clientId,
              redirectUri,
              user.githubId(),
              blankTo(user.githubLogin(), user.username()),
              blankTo(user.displayName(), user.username()),
              codeChallenge,
              method);
      return ResponseEntity.status(HttpStatus.FOUND)
          .location(
              UriComponentsBuilder.fromUriString(redirectUri)
                  .queryParam("code", code)
                  .queryParam("state", state)
                  .build()
                  .encode()
                  .toUri())
          .build();
    }

    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_HTML)
        .body(
            pickerPage(
                clientId, redirectUri, state, responseType, codeChallenge, codeChallengeMethod));
  }

  @PostMapping(
      path = "/mock/github/login/oauth/access_token",
      consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
  @ResponseBody
  public ResponseEntity<Map<String, Object>> accessTokenForm(
      @RequestParam MultiValueMap<String, String> form) {
    return exchangeAccessToken(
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
    return exchangeAccessToken(
        stringVal(body.get("client_id")),
        stringVal(body.get("client_secret")),
        stringVal(body.get("code")),
        stringVal(body.get("redirect_uri")),
        stringVal(body.get("code_verifier")));
  }

  private ResponseEntity<Map<String, Object>> exchangeAccessToken(
      String clientId, String clientSecret, String code, String redirectUri, String codeVerifier) {
    if (!mockEnabled) {
      return ResponseEntity.notFound().build();
    }

    if (!Objects.equals(clientId, githubOAuth.clientId())
        || !Objects.equals(clientSecret, githubOAuth.clientSecret())) {
      return oauthError(HttpStatus.UNAUTHORIZED, "incorrect_client_credentials", "Bad credentials");
    }

    IssuedCode issued = codeStore.consume(code).orElse(null);
    if (issued == null) {
      return oauthError(
          HttpStatus.BAD_REQUEST, "bad_verification_code", "Code is invalid or expired");
    }
    if (!Objects.equals(clientId, issued.clientId())) {
      return oauthError(
          HttpStatus.BAD_REQUEST, "incorrect_client_credentials", "client_id mismatch");
    }
    if (redirectUri != null
        && !redirectUri.isBlank()
        && !Objects.equals(redirectUri, issued.redirectUri())) {
      return oauthError(HttpStatus.BAD_REQUEST, "redirect_uri_mismatch", "redirect_uri mismatch");
    }
    if (issued.codeChallenge() != null && !issued.codeChallenge().isBlank()) {
      if (codeVerifier == null || codeVerifier.isBlank()) {
        return oauthError(HttpStatus.BAD_REQUEST, "invalid_grant", "code_verifier required");
      }
      String method = issued.codeChallengeMethod() == null ? "S256" : issued.codeChallengeMethod();
      if (!"S256".equalsIgnoreCase(method)) {
        return oauthError(HttpStatus.BAD_REQUEST, "invalid_request", "Only S256 PKCE is supported");
      }
      if (!pkceMatches(issued.codeChallenge(), codeVerifier)) {
        return oauthError(HttpStatus.BAD_REQUEST, "invalid_grant", "PKCE verification failed");
      }
    }

    String accessToken = tokenStore.issue(issued.githubId(), issued.login(), issued.displayName());
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("access_token", accessToken);
    body.put("token_type", "bearer");
    body.put("scope", SCOPE);
    return ResponseEntity.ok(body);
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

  private String validateAuthorize(
      String clientId,
      String redirectUri,
      String state,
      String responseType,
      String codeChallengeMethod) {
    if (clientId == null || clientId.isBlank() || !clientId.equals(githubOAuth.clientId())) {
      return "invalid client_id";
    }
    if (redirectUri == null || redirectUri.isBlank()) {
      return "redirect_uri is required";
    }
    if (githubOAuth.redirectUri() != null
        && !githubOAuth.redirectUri().isBlank()
        && !redirectUri.equals(githubOAuth.redirectUri())) {
      return "redirect_uri mismatch";
    }
    if (state == null || state.isBlank()) {
      return "state is required";
    }
    if (responseType == null || !"code".equals(responseType)) {
      return "response_type must be code";
    }
    if (codeChallengeMethod != null
        && !codeChallengeMethod.isBlank()
        && !"S256".equalsIgnoreCase(codeChallengeMethod.trim())) {
      return "Only S256 code_challenge_method is supported";
    }
    return null;
  }

  private String pickerPage(
      String clientId,
      String redirectUri,
      String state,
      String responseType,
      String codeChallenge,
      String codeChallengeMethod) {
    StringBuilder html = new StringBuilder();
    html.append(
        "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>Mock GitHub Login</title>");
    html.append(
        "<style>body{font-family:system-ui,sans-serif;margin:2rem}a{display:block;margin:.5rem"
            + " 0}</style>");
    html.append("</head><body><h1>Mock GitHub — choose a user</h1><ul>");
    List<MockUserDefinition> users = catalog.all();
    for (MockUserDefinition user : users) {
      String label =
          escape(blankTo(user.displayName(), user.username()))
              + " ("
              + escape(blankTo(user.githubLogin(), user.username()))
              + ")"
              + (user.enabled() ? "" : " — disabled");
      if (!user.enabled()) {
        html.append("<li>").append(label).append("</li>");
        continue;
      }
      UriComponentsBuilder link =
          UriComponentsBuilder.fromPath("/mock/github/login/oauth/authorize")
              .queryParam("client_id", clientId)
              .queryParam("redirect_uri", redirectUri)
              .queryParam("state", state)
              .queryParam("response_type", responseType)
              .queryParam("login", user.username());
      if (codeChallenge != null && !codeChallenge.isBlank()) {
        link.queryParam("code_challenge", codeChallenge);
      }
      if (codeChallengeMethod != null && !codeChallengeMethod.isBlank()) {
        link.queryParam("code_challenge_method", codeChallengeMethod);
      }
      // Encode query values: Spring Security state is Base64 and often contains '='.
      // build(true) treats values as already-encoded and throws on that padding.
      html.append("<li><a href=\"")
          .append(escape(link.build().encode().toUriString()))
          .append("\">")
          .append(label)
          .append("</a></li>");
    }
    html.append("</ul>");
    String cancel =
        UriComponentsBuilder.fromPath("/mock/github/login/oauth/authorize")
            .queryParam("client_id", clientId)
            .queryParam("redirect_uri", redirectUri)
            .queryParam("state", state)
            .queryParam("response_type", responseType)
            .queryParam("error", "access_denied")
            .build()
            .encode()
            .toUriString();
    html.append("<p><a href=\"").append(escape(cancel)).append("\">Cancel</a></p></body></html>");
    return html.toString();
  }

  private static String errorPage(String message) {
    return "<!DOCTYPE html><html><body><h1>OAuth error</h1><p>"
        + escape(message)
        + "</p></body></html>";
  }

  private static ResponseEntity<Map<String, Object>> oauthError(
      HttpStatus status, String error, String description) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("error", error);
    body.put("error_description", description);
    return ResponseEntity.status(status).body(body);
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

  private static boolean pkceMatches(String challenge, String verifier) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
      String computed = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
      return computed.equals(challenge);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 unavailable", ex);
    }
  }

  private static String blankTo(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }

  private static String escape(String value) {
    if (value == null) {
      return "";
    }
    return value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;");
  }
}
