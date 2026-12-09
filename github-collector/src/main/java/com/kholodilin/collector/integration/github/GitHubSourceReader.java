package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialCache;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.util.GitHubHttp;
import com.kholodilin.collector.util.HttpClients;
import java.net.URI;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

/** GitHub HTTP observation fetch and response projection. No local storage. */
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubSourceReader {
  private final ExecutionSettings properties;
  private final RestClient client;
  private final GitHubRequestSessionFactory sessions;

  @Autowired
  public GitHubSourceReader(ExecutionSettings properties, GitHubRequestSessionFactory sessions) {
    this(properties, restClient(properties), sessions);
  }

  private GitHubSourceReader(
      ExecutionSettings properties, RestClient client, GitHubRequestSessionFactory sessions) {
    this.properties = Objects.requireNonNull(properties);
    this.client = Objects.requireNonNull(client);
    this.sessions = Objects.requireNonNull(sessions);
  }

  /** Test helper assembling a reader with an explicit session factory graph. */
  public static GitHubSourceReader forTests(
      CredentialCache cache,
      CredentialSettings credentials,
      ExecutionSettings properties,
      LocalGitHubPacer pacer,
      RestClient client,
      JsonMapper json) {
    GitHubRequestSessionFactory sessions =
        new GitHubRequestSessionFactory(
            cache, pacer, credentials, properties, new GitHubJsonProjector(json), json);
    return new GitHubSourceReader(properties, client, sessions);
  }

  public static RestClient restClient(ExecutionSettings properties) {
    return HttpClients.noRedirect(properties.requestTimeout(), properties.requestTimeout());
  }

  public JsonNode fetch(
      String trustedOrigin,
      JobRequest job,
      String key,
      String method,
      String path,
      String body,
      boolean optional) {
    if (!job.deadlineAt().isAfter(java.time.Instant.now())) {
      throw new GitHubSourceUnavailableException();
    }
    String resource = resourceFor(path);
    var session = sessions.open(trustedOrigin, job, resource);
    return session
        .requests()
        .execute(
            trustedOrigin,
            job,
            token -> {
              var request =
                  client
                      .method(HttpMethod.valueOf(method))
                      .uri(
                          URI.create(
                              properties.apiBaseUrl().toString().replaceAll("/+$", "") + path))
                      .headers(
                          h -> {
                            h.setBearerAuth(token);
                            h.set(HttpHeaders.ACCEPT, GitHubHttp.ACCEPT_JSON);
                            h.set(GitHubHttp.API_VERSION_HEADER, GitHubHttp.API_VERSION);
                          })
                      .contentType(MediaType.APPLICATION_JSON);
              if (body != null) {
                request.body(body);
              }
              return request.exchange(
                  (sent, response) -> session.exchange().read(response, key, optional));
            });
  }

  private static String resourceFor(String path) {
    if (path.startsWith("/search/")) {
      return "search";
    }
    if (path.equals("/graphql")) {
      return "graphql";
    }
    return "core";
  }
}
