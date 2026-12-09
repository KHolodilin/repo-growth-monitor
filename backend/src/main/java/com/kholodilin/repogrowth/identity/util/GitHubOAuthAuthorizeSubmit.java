package com.kholodilin.repogrowth.identity.util;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.util.UriComponentsBuilder;

/** Handles mock GitHub authorize form submission. */
public final class GitHubOAuthAuthorizeSubmit {

  private GitHubOAuthAuthorizeSubmit() {}

  public static ResponseEntity<String> submit(
      boolean mockEnabled,
      GitHubOAuthRuntime githubOAuth,
      MockUserCatalog catalog,
      GitHubOAuthCodeStore codeStore,
      String clientId,
      String redirectUri,
      String state,
      String responseType,
      String codeChallenge,
      String codeChallengeMethod,
      String login,
      String password,
      String cancel) {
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
    if (cancel != null) {
      return redirectDenied(redirectUri, state);
    }
    String username = login == null ? "" : login.trim();
    String submittedPassword = password == null ? "" : password;
    MockUserDefinition user = catalog.find(username).orElse(null);
    if (!credentialsOk(user, submittedPassword)) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
          .contentType(MediaType.TEXT_HTML)
          .body(
              GitHubOAuthEmulatorPages.loginFormPage(
                  clientId,
                  redirectUri,
                  state,
                  responseType,
                  codeChallenge,
                  codeChallengeMethod,
                  username,
                  "Incorrect username or password."));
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

  private static boolean credentialsOk(MockUserDefinition user, String submittedPassword) {
    return user != null
        && user.password() != null
        && user.password().equals(submittedPassword)
        && user.enabled();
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

  private static String blankTo(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }
}
