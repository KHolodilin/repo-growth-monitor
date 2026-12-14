package com.kholodilin.repogrowth.identity.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;

class GitHubClientConfigTest {

  @Test
  void mockModeDefaultsToEmulatorEndpoints() {
    AuthProperties properties =
        new AuthProperties(
            "github",
            false,
            Duration.ofHours(8),
            Duration.ofHours(24),
            null,
            null,
            new AuthProperties.GitHub("mock", "cid", "csecret", null, null, null, null));
    ClientRegistration registration =
        new GitHubClientConfig()
            .githubClientRegistrationRepository(properties)
            .findByRegistrationId(GitHubClientConfig.REGISTRATION_ID);
    assertThat(registration.getClientId()).isEqualTo("cid");
    assertThat(registration.getProviderDetails().getAuthorizationUri())
        .isEqualTo(GitHubClientConfig.MOCK_AUTHORIZATION_URI);
    assertThat(registration.getProviderDetails().getTokenUri())
        .isEqualTo(GitHubClientConfig.MOCK_TOKEN_URI);
    assertThat(registration.getProviderDetails().getUserInfoEndpoint().getUri())
        .isEqualTo(GitHubClientConfig.MOCK_USER_INFO_URI);
    assertThat(registration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName())
        .isEqualTo("id");
  }

  @Test
  void liveModeDefaultsToGitHubEndpoints() {
    AuthProperties properties =
        new AuthProperties(
            "github",
            true,
            null,
            null,
            null,
            null,
            new AuthProperties.GitHub(
                "live", "live-id", "live-secret", "https://app/cb", null, null, null));
    ClientRegistration registration = GitHubClientConfig.githubRegistration(properties);
    assertThat(registration.getRedirectUri()).isEqualTo("https://app/cb");
    assertThat(registration.getProviderDetails().getAuthorizationUri())
        .isEqualTo(GitHubClientConfig.LIVE_AUTHORIZATION_URI);
    assertThat(registration.getProviderDetails().getTokenUri())
        .isEqualTo(GitHubClientConfig.LIVE_TOKEN_URI);
    assertThat(registration.getProviderDetails().getUserInfoEndpoint().getUri())
        .isEqualTo(GitHubClientConfig.LIVE_USER_INFO_URI);
  }
}
