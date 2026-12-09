package com.kholodilin.repogrowth.identity.util;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore.IssuedCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Access-token exchange for the mock GitHub OAuth emulator. */
public final class GitHubOAuthTokenExchange {

  private static final String SCOPE = "read:user";

  private GitHubOAuthTokenExchange() {}

  public static ResponseEntity<Map<String, Object>> exchange(
      boolean mockEnabled,
      GitHubOAuthRuntime githubOAuth,
      GitHubOAuthCodeStore codeStore,
      GitHubOAuthAccessTokenStore tokenStore,
      String clientId,
      String clientSecret,
      String code,
      String redirectUri,
      String codeVerifier) {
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
    ResponseEntity<Map<String, Object>> mismatch = issuedMismatch(clientId, redirectUri, issued);
    if (mismatch != null) {
      return mismatch;
    }
    ResponseEntity<Map<String, Object>> pkce = verifyPkce(issued, codeVerifier);
    if (pkce != null) {
      return pkce;
    }
    String accessToken = tokenStore.issue(issued.githubId(), issued.login(), issued.displayName());
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("access_token", accessToken);
    body.put("token_type", "bearer");
    body.put("scope", SCOPE);
    return ResponseEntity.ok(body);
  }

  private static ResponseEntity<Map<String, Object>> issuedMismatch(
      String clientId, String redirectUri, IssuedCode issued) {
    if (!Objects.equals(clientId, issued.clientId())) {
      return oauthError(
          HttpStatus.BAD_REQUEST, "incorrect_client_credentials", "client_id mismatch");
    }
    if (redirectUri != null
        && !redirectUri.isBlank()
        && !Objects.equals(redirectUri, issued.redirectUri())) {
      return oauthError(HttpStatus.BAD_REQUEST, "redirect_uri_mismatch", "redirect_uri mismatch");
    }
    return null;
  }

  private static ResponseEntity<Map<String, Object>> verifyPkce(
      IssuedCode issued, String codeVerifier) {
    if (issued.codeChallenge() == null || issued.codeChallenge().isBlank()) {
      return null;
    }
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
    return null;
  }

  public static ResponseEntity<Map<String, Object>> oauthError(
      HttpStatus status, String error, String description) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("error", error);
    body.put("error_description", description);
    return ResponseEntity.status(status).body(body);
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
}
