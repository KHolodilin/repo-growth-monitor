package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.configuration.CollectorRestClientConfiguration;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.util.AccessSourceGuard;
import com.kholodilin.collector.util.AccessSourcePolicy.SourceKind;
import com.kholodilin.collector.util.AccessSourcePolicy.Visibility;
import com.kholodilin.collector.util.GitHubHttp;
import java.net.URI;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.*;

/** GitHub HTTP observation fetch and response projection. No local storage. */
@RequiredArgsConstructor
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

  @Qualifier(CollectorRestClientConfiguration.GITHUB_API_REST_CLIENT)
  private final RestClient client;

  private final CredentialedGitHubRequest requests;
  private final GitHubResponseExchange exchange;
  private final GitHubRequestLimiter limiter;
  private final Clock clock;

  public JsonNode fetch(
      String trustedOrigin,
      JobRequest job,
      String key,
      String method,
      String path,
      String body,
      boolean optional) {
    if (!job.deadlineAt().isAfter(clock.instant())) {
      throw new GitHubSourceUnavailableException();
    }
    // Default production path uses the assigned client token only (TZ §5). Public bot / anonymous
    // routes must pass an explicit SourceKind after capability negotiation.
    AccessSourceGuard.assertAllowed(job, Visibility.UNKNOWN, SourceKind.ASSIGNED_CLIENT, false);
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
                                  properties.apiBaseUrl().toString().replaceAll("/+$", "") + path))
                          .headers(h -> {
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
