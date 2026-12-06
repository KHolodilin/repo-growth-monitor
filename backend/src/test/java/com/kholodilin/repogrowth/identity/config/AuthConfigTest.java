package com.kholodilin.repogrowth.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.identity.security.AuthProvider;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class AuthConfigTest {

  private final AuthConfig config = new AuthConfig();

  @Test
  void acceptsMockOutsideProduction() {
    AuthProperties properties =
        new AuthProperties(
            "mock", false, Duration.ofHours(1), Duration.ofHours(2), null, null, null);
    assertThat(config.authProvider(properties)).isEqualTo(AuthProvider.MOCK);
    assertThat(properties.sessionIdle()).isEqualTo(Duration.ofHours(1));
    assertThat(properties.mock().usersLocation()).contains("mock-users");
  }

  @Test
  void rejectsMockInProduction() {
    AuthProperties properties = new AuthProperties("mock", true, null, null, null, null, null);
    assertThatThrownBy(() -> config.authProvider(properties))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("forbidden");
  }

  @Test
  void requiresOidcFields() {
    AuthProperties missingIssuer =
        new AuthProperties(
            "zitadel",
            true,
            null,
            null,
            new AuthProperties.Oidc(null, "id", "secret", null, null),
            null,
            null);
    assertThatThrownBy(() -> config.authProvider(missingIssuer))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("issuer-uri");

    AuthProperties missingClient =
        new AuthProperties(
            "keycloak",
            false,
            null,
            null,
            new AuthProperties.Oidc("https://idp.example", " ", "secret", null, "openid"),
            null,
            null);
    assertThatThrownBy(() -> config.authProvider(missingClient))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("client-id");

    AuthProperties missingSecret =
        new AuthProperties(
            "zitadel",
            false,
            null,
            null,
            new AuthProperties.Oidc("https://idp.example", "client", "", null, null),
            null,
            null);
    assertThatThrownBy(() -> config.authProvider(missingSecret))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("client-secret");
  }

  @Test
  void acceptsCompleteOidc() {
    AuthProperties properties =
        new AuthProperties(
            "zitadel",
            true,
            null,
            null,
            new AuthProperties.Oidc(
                "https://idp.example",
                "client",
                "secret",
                "https://app/callback",
                "openid profile"),
            null,
            null);
    assertThat(config.authProvider(properties)).isEqualTo(AuthProvider.ZITADEL);
    assertThat(properties.scopes()).containsExactly("openid", "profile");
  }

  @Test
  void requiresGitHubFieldsAndRejectsMockModeInProduction() {
    AuthProperties missingClient =
        new AuthProperties(
            "github",
            false,
            null,
            null,
            null,
            null,
            new AuthProperties.GitHub("live", " ", "secret", null, null, null, null));
    assertThatThrownBy(() -> config.authProvider(missingClient))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("client-id");

    AuthProperties missingSecret =
        new AuthProperties(
            "github",
            false,
            null,
            null,
            null,
            null,
            new AuthProperties.GitHub("live", "id", "", null, null, null, null));
    assertThatThrownBy(() -> config.authProvider(missingSecret))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("client-secret");

    AuthProperties mockInProduction =
        new AuthProperties(
            "github",
            true,
            null,
            null,
            null,
            null,
            new AuthProperties.GitHub("mock", "id", "secret", null, null, null, null));
    assertThatThrownBy(() -> config.authProvider(mockInProduction))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("auth.github.mode=mock");
  }
}
