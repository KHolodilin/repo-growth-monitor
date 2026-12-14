package com.kholodilin.repogrowth.identity.model;

/** Non-secret GitHub OAuth runtime tip for controllers/security (not a config type). */
public record GitHubOAuthRuntime(
    GitHubOAuthMode mode, String clientId, String clientSecret, String redirectUri) {

  public boolean mockMode() {
    return mode == GitHubOAuthMode.MOCK;
  }
}
