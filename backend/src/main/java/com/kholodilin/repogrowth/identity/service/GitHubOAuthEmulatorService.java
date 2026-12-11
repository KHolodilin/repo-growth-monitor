package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore.IssuedCode;
import com.kholodilin.repogrowth.identity.util.GitHubOAuthAuthorizeRules;
import com.kholodilin.repogrowth.identity.util.GitHubOAuthPkce;
import com.kholodilin.repogrowth.identity.util.MockPasswords;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Authorize-submit and access-token use-cases of the mock GitHub OAuth emulator. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "auth.provider", havingValue = "github")
@ConditionalOnProperty(name = "auth.github.mode", havingValue = "mock")
public class GitHubOAuthEmulatorService {

  public sealed interface AuthorizeOutcome {
    record InvalidRequest(String message) implements AuthorizeOutcome {}

    record Denied() implements AuthorizeOutcome {}

    record BadCredentials(String username) implements AuthorizeOutcome {}

    record CodeIssued(String code) implements AuthorizeOutcome {}
  }

  public sealed interface TokenOutcome {
    record Issued(String accessToken) implements TokenOutcome {}

    record Rejected(TokenError error) implements TokenOutcome {}
  }

  /** OAuth protocol failures; {@code unauthorized} maps to HTTP 401 instead of 400. */
  public enum TokenError {
    INCORRECT_CLIENT_CREDENTIALS("incorrect_client_credentials", "Bad credentials", true),
    BAD_VERIFICATION_CODE("bad_verification_code", "Code is invalid or expired", false),
    CLIENT_ID_MISMATCH("incorrect_client_credentials", "client_id mismatch", false),
    REDIRECT_URI_MISMATCH("redirect_uri_mismatch", "redirect_uri mismatch", false),
    CODE_VERIFIER_REQUIRED("invalid_grant", "code_verifier required", false),
    UNSUPPORTED_PKCE_METHOD("invalid_request", "Only S256 PKCE is supported", false),
    PKCE_FAILED("invalid_grant", "PKCE verification failed", false);

    private final String error;
    private final String description;
    private final boolean unauthorized;

    TokenError(String error, String description, boolean unauthorized) {
      this.error = error;
      this.description = description;
      this.unauthorized = unauthorized;
    }

    public String error() {
      return error;
    }

    public String description() {
      return description;
    }

    public boolean unauthorized() {
      return unauthorized;
    }
  }

  public static final String TOKEN_SCOPE = "read:user";

  private final GitHubOAuthRuntime githubOAuth;
  private final MockUserCatalog catalog;
  private final GitHubOAuthCodeStore codeStore;
  private final GitHubOAuthAccessTokenStore tokenStore;

  public AuthorizeOutcome submitAuthorize(
      String clientId,
      String redirectUri,
      String state,
      String responseType,
      String codeChallenge,
      String codeChallengeMethod,
      String login,
      String password,
      String cancel) {
    String validationError =
        GitHubOAuthAuthorizeRules.validate(
            githubOAuth, clientId, redirectUri, state, responseType, codeChallengeMethod);
    if (validationError != null) {
      return new AuthorizeOutcome.InvalidRequest(validationError);
    }
    if (cancel != null) {
      return new AuthorizeOutcome.Denied();
    }
    String username = login == null ? "" : login.trim();
    String submittedPassword = password == null ? "" : password;
    MockUserDefinition user = catalog.find(username).orElse(null);
    if (!credentialsOk(user, submittedPassword)) {
      return new AuthorizeOutcome.BadCredentials(username);
    }
    String method = GitHubOAuthAuthorizeRules.normalizedChallengeMethod(codeChallengeMethod);
    String code =
        codeStore.issue(
            clientId,
            redirectUri,
            user.githubId(),
            blankTo(user.githubLogin(), user.username()),
            blankTo(user.displayName(), user.username()),
            codeChallenge,
            method);
    return new AuthorizeOutcome.CodeIssued(code);
  }

  public TokenOutcome exchangeToken(
      String clientId, String clientSecret, String code, String redirectUri, String codeVerifier) {
    if (!Objects.equals(clientId, githubOAuth.clientId())
        || !Objects.equals(clientSecret, githubOAuth.clientSecret())) {
      return new TokenOutcome.Rejected(TokenError.INCORRECT_CLIENT_CREDENTIALS);
    }
    IssuedCode issued = codeStore.consume(code).orElse(null);
    if (issued == null) {
      return new TokenOutcome.Rejected(TokenError.BAD_VERIFICATION_CODE);
    }
    TokenError mismatch = issuedMismatch(clientId, redirectUri, issued);
    if (mismatch != null) {
      return new TokenOutcome.Rejected(mismatch);
    }
    TokenError pkce = verifyPkce(issued, codeVerifier);
    if (pkce != null) {
      return new TokenOutcome.Rejected(pkce);
    }
    return new TokenOutcome.Issued(
        tokenStore.issue(issued.githubId(), issued.login(), issued.displayName()));
  }

  private static TokenError issuedMismatch(String clientId, String redirectUri, IssuedCode issued) {
    if (!Objects.equals(clientId, issued.clientId())) {
      return TokenError.CLIENT_ID_MISMATCH;
    }
    if (redirectUri != null
        && !redirectUri.isBlank()
        && !Objects.equals(redirectUri, issued.redirectUri())) {
      return TokenError.REDIRECT_URI_MISMATCH;
    }
    return null;
  }

  private static TokenError verifyPkce(IssuedCode issued, String codeVerifier) {
    if (issued.codeChallenge() == null || issued.codeChallenge().isBlank()) {
      return null;
    }
    if (codeVerifier == null || codeVerifier.isBlank()) {
      return TokenError.CODE_VERIFIER_REQUIRED;
    }
    String method = issued.codeChallengeMethod() == null ? "S256" : issued.codeChallengeMethod();
    if (!"S256".equalsIgnoreCase(method)) {
      return TokenError.UNSUPPORTED_PKCE_METHOD;
    }
    if (!GitHubOAuthPkce.s256Matches(issued.codeChallenge(), codeVerifier)) {
      return TokenError.PKCE_FAILED;
    }
    return null;
  }

  private static boolean credentialsOk(MockUserDefinition user, String submittedPassword) {
    return user != null && MockPasswords.matches(user, submittedPassword) && user.enabled();
  }

  private static String blankTo(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }
}
