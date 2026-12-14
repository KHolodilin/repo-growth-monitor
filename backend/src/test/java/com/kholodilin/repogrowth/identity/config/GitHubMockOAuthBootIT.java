package com.kholodilin.repogrowth.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.identity.controller.GitHubOAuthEmulatorController;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthAccessTokenStore;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthCodeStore;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Boots the same GitHub mock-OAuth shape used by {@code docker-compose.mock.yml} / e2e so store
 * constructor wiring cannot regress to a failed container start.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GitHubMockOAuthBootIT {

  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:18.6")
          .withDatabaseName("repogrowth")
          .withUsername("postgres")
          .withPassword("postgres");

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void props(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET TIME ZONE 'UTC'");
    registry.add("collection.workers", () -> "0");
    registry.add("search.workers", () -> "0");
    registry.add("spring.task.scheduling.enabled", () -> "false");
    registry.add("collection.planner.enabled", () -> "false");
    registry.add("app.timezone", () -> "UTC");
    registry.add("auth.provider", () -> "github");
    registry.add("auth.production", () -> "false");
    registry.add("auth.github.mode", () -> "mock");
    registry.add("auth.github.client-id", () -> "rgm-mock-github");
    registry.add("auth.github.client-secret", () -> "rgm-mock-github-secret");
    registry.add(
        "auth.github.authorization-uri",
        () -> "http://localhost:8082/mock/github/login/oauth/authorize");
    registry.add(
        "auth.github.token-uri",
        () -> "http://127.0.0.1:8080/mock/github/login/oauth/access_token");
    registry.add("auth.github.user-info-uri", () -> "http://127.0.0.1:8080/mock/github/user");
    registry.add("springdoc.api-docs.enabled", () -> "false");
    registry.add("springdoc.swagger-ui.enabled", () -> "false");
    registry.add("management.server.port", () -> "-1");
  }

  @Autowired ApplicationContext context;
  @Autowired MockMvc mockMvc;
  @Autowired ClientRegistrationRepository clients;
  @Autowired GitHubOAuthCodeStore codeStore;
  @Autowired GitHubOAuthAccessTokenStore tokenStore;
  @Autowired GitHubOAuthEmulatorController emulator;

  @Test
  void bootsGithubMockOAuthAndServesLogin() throws Exception {
    assertThat(context.getBean(GitHubOAuthCodeStore.class)).isSameAs(codeStore);
    assertThat(context.getBean(GitHubOAuthAccessTokenStore.class)).isSameAs(tokenStore);
    assertThat(emulator).isNotNull();
    assertThat(clients.findByRegistrationId(GitHubClientConfig.REGISTRATION_ID)).isNotNull();
    mockMvc.perform(get("/login")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/me")).andExpect(status().isOk());
    // /me and nested cabinet shells are SpaController routes; test classpath ships index.html.
    // "me" must stay reserved so PublicPageController cannot steal /me/{segment}.
    for (String path : new String[] {"/me", "/me/github-access", "/me/repositories"}) {
      mockMvc
          .perform(get(path).accept(MediaType.TEXT_HTML))
          .andExpect(status().isOk())
          .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
          .andExpect(content().string(containsString("test-spa")));
    }
  }

  @Test
  void authorizeRendersLoginFormForSeededUsers() throws Exception {
    String redirect =
        mockMvc
            .perform(get("/oauth2/authorization/github"))
            .andExpect(status().is3xxRedirection())
            .andReturn()
            .getResponse()
            .getRedirectedUrl();
    assertThat(redirect).contains("/mock/github/login/oauth/authorize");

    String pathAndQuery = redirect.substring(redirect.indexOf("/mock/github"));
    String path = pathAndQuery;
    String query = "";
    int q = pathAndQuery.indexOf('?');
    if (q >= 0) {
      path = pathAndQuery.substring(0, q);
      query = pathAndQuery.substring(q + 1);
    }
    MockHttpServletRequestBuilder builder = get(path);
    for (String pair : query.split("&")) {
      if (pair.isBlank()) {
        continue;
      }
      int eq = pair.indexOf('=');
      String key = eq < 0 ? pair : pair.substring(0, eq);
      String value =
          eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
      builder = builder.param(key, value);
    }

    String html =
        mockMvc
            .perform(builder)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).contains("Sign in to GitHub");
    assertThat(html).contains("name=\"login\"");
    assertThat(html).contains("name=\"password\"");
    assertThat(html).doesNotContain("choose a user");
  }
}
