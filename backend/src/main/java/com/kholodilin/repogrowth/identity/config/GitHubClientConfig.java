package com.kholodilin.repogrowth.identity.config;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthMode;
import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

@Configuration
public class GitHubClientConfig {

  public static final String REGISTRATION_ID = "github";

  public static final String LIVE_AUTHORIZATION_URI = "https://github.com/login/oauth/authorize";
  public static final String LIVE_TOKEN_URI = "https://github.com/login/oauth/access_token";
  public static final String LIVE_USER_INFO_URI = "https://api.github.com/user";

  /** Browser-facing mock authorize path (public origin in Docker). */
  public static final String MOCK_AUTHORIZATION_URI = "/mock/github/login/oauth/authorize";

  /** Backend-facing mock token/user paths (loopback inside the app container). */
  public static final String MOCK_TOKEN_URI =
      "http://127.0.0.1:8080/mock/github/login/oauth/access_token";

  public static final String MOCK_USER_INFO_URI = "http://127.0.0.1:8080/mock/github/user";

  @Bean
  @ConditionalOnProperty(name = "auth.provider", havingValue = "github")
  public GitHubOAuthRuntime githubOAuthRuntime(AuthProperties properties) {
    AuthProperties.GitHub github = properties.github();
    return new GitHubOAuthRuntime(
        github.oauthMode(), github.clientId(), github.clientSecret(), github.redirectUri());
  }

  @Bean
  @ConditionalOnProperty(name = "auth.provider", havingValue = "github")
  public ClientRegistrationRepository githubClientRegistrationRepository(
      AuthProperties properties) {
    return new InMemoryClientRegistrationRepository(githubRegistration(properties));
  }

  static ClientRegistration githubRegistration(AuthProperties properties) {
    AuthProperties.GitHub github = properties.github();
    GitHubOAuthMode mode = github.oauthMode();
    String redirect =
        github.redirectUri() == null || github.redirectUri().isBlank()
            ? "{baseUrl}/login/oauth2/code/{registrationId}"
            : github.redirectUri();
    String authorizationUri =
        firstNonBlank(
            github.authorizationUri(),
            mode == GitHubOAuthMode.MOCK ? MOCK_AUTHORIZATION_URI : LIVE_AUTHORIZATION_URI);
    String tokenUri =
        firstNonBlank(
            github.tokenUri(), mode == GitHubOAuthMode.MOCK ? MOCK_TOKEN_URI : LIVE_TOKEN_URI);
    String userInfoUri =
        firstNonBlank(
            github.userInfoUri(),
            mode == GitHubOAuthMode.MOCK ? MOCK_USER_INFO_URI : LIVE_USER_INFO_URI);
    return ClientRegistration.withRegistrationId(REGISTRATION_ID)
        .clientId(github.clientId())
        .clientSecret(github.clientSecret())
        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        .redirectUri(redirect)
        .scope("read:user")
        .authorizationUri(authorizationUri)
        .tokenUri(tokenUri)
        .userInfoUri(userInfoUri)
        .userNameAttributeName("id")
        .clientName("GitHub")
        .build();
  }

  private static String firstNonBlank(String configured, String fallback) {
    if (configured == null || configured.isBlank()) {
      return fallback;
    }
    return configured.trim();
  }
}
