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

/**
 * Mock GitHub OAuth endpoints used when {@code auth.github.mode=mock}. Browser authorize shows a
 * GitHub-styled username/password form backed by {@code auth/mock-users.yml}; live mode uses real
 * GitHub and never loads this controller.
 */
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

    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_HTML)
        .body(
            loginFormPage(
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

    if (cancel != null) {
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

    String username = login == null ? "" : login.trim();
    String submittedPassword = password == null ? "" : password;
    MockUserDefinition user = catalog.find(username).orElse(null);
    if (user == null
        || user.password() == null
        || !user.password().equals(submittedPassword)
        || !user.enabled()) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
          .contentType(MediaType.TEXT_HTML)
          .body(
              loginFormPage(
                  clientId,
                  redirectUri,
                  state,
                  responseType,
                  codeChallenge,
                  codeChallengeMethod,
                  username,
                  "Incorrect username or password."));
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

  private String loginFormPage(
      String clientId,
      String redirectUri,
      String state,
      String responseType,
      String codeChallenge,
      String codeChallengeMethod,
      String loginValue,
      String errorMessage) {
    StringBuilder html = new StringBuilder();
    html.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">");
    html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">");
    html.append("<title>Sign in to GitHub · Mock</title>");
    html.append("<style>");
    html.append(
        "body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;");
    html.append(
        "background:#f6f8fa;color:#1f2328;font-family:-apple-system,BlinkMacSystemFont,\"Segoe"
            + " UI\",Helvetica,Arial,sans-serif;}");
    html.append(
        ".card{width:100%;max-width:20.5rem;padding:1.5rem;border:1px solid"
            + " #d0d7de;border-radius:6px;background:#ffffff;box-shadow:0 1px 3px"
            + " rgba(31,35,40,.04);}");
    html.append(".mark{display:flex;justify-content:center;margin-bottom:1rem;color:#1f2328;}");
    html.append("h1{margin:0 0 1rem;font-size:1.25rem;font-weight:300;text-align:center;}");
    html.append(
        "label{display:block;font-size:0.875rem;font-weight:600;margin:0.75rem 0 0.35rem;}");
    html.append(
        "input[type=text],input[type=password]{width:100%;box-sizing:border-box;padding:0.4rem"
            + " 0.75rem;border:1px solid #d0d7de;border-radius:6px;background:#ffffff;color:#1f2328;}");
    html.append("input:focus{outline:2px solid #0969da;outline-offset:-1px;border-color:#0969da;}");
    html.append(
        "button[type=submit]{width:100%;margin-top:1rem;padding:0.55rem"
            + " 1rem;border:0;border-radius:6px;background:#1f883d;color:#fff;font-weight:600;cursor:pointer;}");
    html.append("button[type=submit]:hover{background:#1a7f37;}");
    html.append(
        ".error{margin:0 0 0.75rem;padding:0.6rem 0.75rem;border:1px solid"
            + " #ff8182;border-radius:6px;background:#ffebe9;color:#cf222e;font-size:0.875rem;}");
    html.append(
        ".cancel{display:block;margin-top:1rem;text-align:center;color:#0969da;font-size:0.875rem;text-decoration:none;}");
    html.append(".hint{margin:1rem 0 0;color:#656d76;font-size:0.75rem;text-align:center;}");
    html.append("</style></head><body><main class=\"card\">");
    html.append("<div class=\"mark\" aria-hidden=\"true\">");
    html.append(
        "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"48\" height=\"48\" viewBox=\"0 0 16"
            + " 16\" fill=\"currentColor\">");
    html.append(
        "<path d=\"M8 0C3.58 0 0 3.58 0 8c0 3.54 2.29 6.53 5.47 7.59.4.07.55-.17.55-.38"
            + " 0-.19-.01-.82-.01-1.49-2.01.37-2.53-.49-2.69-.94-.09-.23-.48-.94-.82-1.13-.28-.15-.68-.52-.01-.53.63-.01"
            + " 1.08.58 1.23.82.72 1.21 1.87.87 2.33.66.07-.52.28-.87.51-1.07-1.78-.2-3.64-.89-3.64-3.95"
            + " 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.21 2.2.82.64-.18 1.32-.27"
            + " 2-.27s1.36.09 2 .27c1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82"
            + " 1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95.29.25.54.73.54 1.48 0"
            + " 1.07-.01 1.93-.01 2.2 0 .21.15.46.55.38A8.013 8.013 0 0 0 16 8c0-4.42-3.58-8-8-8z\"/>");
    html.append("</svg></div>");
    html.append("<h1>Sign in to GitHub</h1>");
    if (errorMessage != null && !errorMessage.isBlank()) {
      html.append("<p class=\"error\" role=\"alert\">").append(escape(errorMessage)).append("</p>");
    }
    html.append("<form method=\"post\" action=\"/mock/github/login/oauth/authorize\">");
    html.append("<input type=\"hidden\" name=\"client_id\" value=\"")
        .append(escape(clientId))
        .append("\">");
    html.append("<input type=\"hidden\" name=\"redirect_uri\" value=\"")
        .append(escape(redirectUri))
        .append("\">");
    html.append("<input type=\"hidden\" name=\"state\" value=\"")
        .append(escape(state))
        .append("\">");
    html.append("<input type=\"hidden\" name=\"response_type\" value=\"")
        .append(escape(responseType))
        .append("\">");
    if (codeChallenge != null && !codeChallenge.isBlank()) {
      html.append("<input type=\"hidden\" name=\"code_challenge\" value=\"")
          .append(escape(codeChallenge))
          .append("\">");
    }
    if (codeChallengeMethod != null && !codeChallengeMethod.isBlank()) {
      html.append("<input type=\"hidden\" name=\"code_challenge_method\" value=\"")
          .append(escape(codeChallengeMethod))
          .append("\">");
    }
    html.append("<label for=\"login\">Username or email address</label>");
    html.append(
        "<input id=\"login\" name=\"login\" type=\"text\" autocomplete=\"username\" required");
    if (loginValue != null && !loginValue.isBlank()) {
      html.append(" value=\"").append(escape(loginValue)).append("\"");
    }
    html.append(">");
    html.append("<label for=\"password\">Password</label>");
    html.append(
        "<input id=\"password\" name=\"password\" type=\"password\""
            + " autocomplete=\"current-password\" required>");
    html.append("<button type=\"submit\">Sign in</button>");
    html.append("<button class=\"cancel\" type=\"submit\" name=\"cancel\" value=\"1\"");
    html.append(
        " style=\"display:block;width:100%;margin-top:1rem;padding:0;border:0;background:transparent;");
    html.append("color:#0969da;font-size:0.875rem;cursor:pointer;\">Cancel</button>");
    html.append("</form>");
    html.append(
        "<p class=\"hint\">Mock GitHub (AUTH_GITHUB_MODE=mock). Use credentials from"
            + " mock-users.yml.</p>");
    html.append("</main></body></html>");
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
