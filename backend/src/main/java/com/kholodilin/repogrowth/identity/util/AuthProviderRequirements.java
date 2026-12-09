package com.kholodilin.repogrowth.identity.util;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthMode;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.config.AuthProperties;

/** Validates auth configuration for the selected {@link AuthProvider}. */
public final class AuthProviderRequirements {

  private AuthProviderRequirements() {}

  public static void validate(AuthProperties properties, AuthProvider provider) {
    if (properties.production() && provider == AuthProvider.MOCK) {
      throw new IllegalStateException("AUTH_PROVIDER=mock is forbidden when auth.production=true");
    }
    if (provider.isOidc()) {
      requireOidc(properties, provider);
    }
    if (provider == AuthProvider.GITHUB) {
      requireGitHub(properties);
    }
  }

  private static void requireOidc(AuthProperties properties, AuthProvider provider) {
    AuthProperties.Oidc oidc = properties.oidc();
    String label = provider.issuerLabel();
    requireText(oidc.issuerUri(), "auth.oidc.issuer-uri is required for AUTH_PROVIDER=" + label);
    requireText(oidc.clientId(), "auth.oidc.client-id is required for AUTH_PROVIDER=" + label);
    requireText(
        oidc.clientSecret(), "auth.oidc.client-secret is required for AUTH_PROVIDER=" + label);
  }

  private static void requireGitHub(AuthProperties properties) {
    AuthProperties.GitHub github = properties.github();
    if (properties.production() && github.oauthMode() == GitHubOAuthMode.MOCK) {
      throw new IllegalStateException(
          "auth.github.mode=mock is forbidden when auth.production=true");
    }
    requireText(github.clientId(), "auth.github.client-id is required for AUTH_PROVIDER=github");
    requireText(
        github.clientSecret(), "auth.github.client-secret is required for AUTH_PROVIDER=github");
  }

  private static void requireText(String value, String message) {
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(message);
    }
  }
}
