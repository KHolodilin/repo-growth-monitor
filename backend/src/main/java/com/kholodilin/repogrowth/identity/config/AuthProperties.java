package com.kholodilin.repogrowth.identity.config;

import com.kholodilin.repogrowth.identity.github.GitHubOAuthMode;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "auth")
public record AuthProperties(
    String provider,
    boolean production,
    Duration sessionIdle,
    Duration sessionAbsolute,
    Oidc oidc,
    Mock mock,
    GitHub github) {
  public AuthProperties {
    if (sessionIdle == null) {
      sessionIdle = Duration.ofHours(8);
    }
    if (sessionAbsolute == null) {
      sessionAbsolute = Duration.ofHours(24);
    }
    if (oidc == null) {
      oidc = new Oidc(null, null, null, null, "openid profile email");
    }
    if (mock == null) {
      mock = new Mock("classpath:auth/mock-users.yml");
    }
    if (github == null) {
      github = new GitHub("mock", null, null, null, null, null, null);
    }
  }

  public record Oidc(
      String issuerUri, String clientId, String clientSecret, String redirectUri, String scope) {
    public Oidc {
      if (scope == null || scope.isBlank()) {
        scope = "openid profile email";
      }
    }
  }

  public record Mock(String usersLocation) {
    public Mock {
      if (usersLocation == null || usersLocation.isBlank()) {
        usersLocation = "classpath:auth/mock-users.yml";
      }
    }
  }

  public record GitHub(
      String mode,
      String clientId,
      String clientSecret,
      String redirectUri,
      String authorizationUri,
      String tokenUri,
      String userInfoUri) {
    public GitHub {
      if (mode == null || mode.isBlank()) {
        mode = "mock";
      }
    }

    public GitHubOAuthMode oauthMode() {
      return GitHubOAuthMode.parse(mode);
    }
  }

  public List<String> scopes() {
    return List.of(oidc.scope().trim().split("\\s+"));
  }

  public AuthSettings toSettings() {
    AuthProvider parsed = AuthProvider.parse(provider);
    boolean mockCatalog =
        parsed == AuthProvider.MOCK
            || (parsed == AuthProvider.GITHUB && github.oauthMode() == GitHubOAuthMode.MOCK);
    return new AuthSettings(
        sessionIdle, sessionAbsolute, oidc.issuerUri(), mock.usersLocation(), mockCatalog);
  }
}
