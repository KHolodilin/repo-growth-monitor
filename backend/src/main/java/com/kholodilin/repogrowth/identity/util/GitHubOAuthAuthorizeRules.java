package com.kholodilin.repogrowth.identity.util;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import java.util.Locale;

/** Authorization-request validation for the mock GitHub OAuth emulator. */
public final class GitHubOAuthAuthorizeRules {

  private GitHubOAuthAuthorizeRules() {}

  public static String validate(
      GitHubOAuthRuntime githubOAuth,
      String clientId,
      String redirectUri,
      String state,
      String responseType,
      String codeChallengeMethod) {
    String clientError = clientIdError(githubOAuth, clientId);
    if (clientError != null) {
      return clientError;
    }
    String redirectError = redirectUriError(githubOAuth, redirectUri);
    if (redirectError != null) {
      return redirectError;
    }
    if (state == null || state.isBlank()) {
      return "state is required";
    }
    if (responseType == null || !"code".equals(responseType)) {
      return "response_type must be code";
    }
    if (unsupportedChallengeMethod(codeChallengeMethod)) {
      return "Only S256 code_challenge_method is supported";
    }
    return null;
  }

  private static String clientIdError(GitHubOAuthRuntime githubOAuth, String clientId) {
    if (clientId == null || clientId.isBlank() || !clientId.equals(githubOAuth.clientId())) {
      return "invalid client_id";
    }
    return null;
  }

  private static String redirectUriError(GitHubOAuthRuntime githubOAuth, String redirectUri) {
    if (redirectUri == null || redirectUri.isBlank()) {
      return "redirect_uri is required";
    }
    if (githubOAuth.redirectUri() != null
        && !githubOAuth.redirectUri().isBlank()
        && !redirectUri.equals(githubOAuth.redirectUri())) {
      return "redirect_uri mismatch";
    }
    return null;
  }

  private static boolean unsupportedChallengeMethod(String codeChallengeMethod) {
    return codeChallengeMethod != null
        && !codeChallengeMethod.isBlank()
        && !"S256".equalsIgnoreCase(codeChallengeMethod.trim());
  }

  public static String normalizedChallengeMethod(String codeChallengeMethod) {
    return codeChallengeMethod == null || codeChallengeMethod.isBlank()
        ? null
        : codeChallengeMethod.trim().toUpperCase(Locale.ROOT);
  }
}
