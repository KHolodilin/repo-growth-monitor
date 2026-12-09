package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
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
  private final CredentialedGitHubRequest requests;
  private final GitHubResponseExchange exchange;
  private final GitHubRequestLimiter limiter;

  @Autowired
  public GitHubSourceReader(
      ExecutionSettings properties,
      CredentialedGitHubRequest requests,
      GitHubResponseExchange exchange,
      GitHubRequestLimiter limiter) {
    this(properties, restClient(properties), requests, exchange, limiter);
  }

  GitHubSourceReader(
      ExecutionSettings properties,
      RestClient client,
      CredentialedGitHubRequest requests,
      GitHubResponseExchange exchange,
      GitHubRequestLimiter limiter) {
    this.properties = Objects.requireNonNull(properties);
    this.client = Objects.requireNonNull(client);
    this.requests = Objects.requireNonNull(requests);
    this.exchange = Objects.requireNonNull(exchange);
    this.limiter = Objects.requireNonNull(limiter);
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
    return limiter.withRequest(
        trustedOrigin,
        job,
        resource,
        () ->
            requests.execute(
                trustedOrigin,
                job,
                token -> {
                  var request =
                      client
                          .method(HttpMethod.valueOf(method))
                          .uri(
                              URI.create(
                                  properties.apiBaseUrl().toString().replaceAll("/+$", "")
                                      + path))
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
                      (sent, response) -> exchange.read(response, key, optional));
                }));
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
