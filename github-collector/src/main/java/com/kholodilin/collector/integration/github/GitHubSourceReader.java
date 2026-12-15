package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.configuration.CollectorRestClientConfiguration;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.util.AccessSourceGuard;
import com.kholodilin.collector.util.AccessSourcePolicy.SourceKind;
import com.kholodilin.collector.util.AccessSourcePolicy.Visibility;
import com.kholodilin.collector.util.ConditionalGetPolicy;
import com.kholodilin.collector.util.ConditionalGetPolicy.Validators;
import com.kholodilin.collector.util.GitHubHttp;
import java.net.URI;
import java.time.Clock;
import java.util.Optional;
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
  private final ConditionalGetExchange conditional;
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
    String pageKey = ConditionalGetPolicy.pageKey(scopePrefix(trustedOrigin, job) + path, null);
    boolean conditionalGet = "GET".equalsIgnoreCase(method) && body == null;
    return limiter.withRequest(
        trustedOrigin,
        job,
        resource,
        () ->
            requests.execute(
                trustedOrigin,
                job,
                token -> {
                  if (!conditionalGet) {
                    return exchangeOnce(token, method, path, body, key, optional, pageKey, Optional.empty());
                  }
                  return conditional.fetchWithOptionalRefetch(
                      pageKey,
                      validators ->
                          exchangeOnce(token, method, path, body, key, optional, pageKey, validators),
                      validators ->
                          exchangeOnce(token, method, path, body, key, optional, pageKey, validators));
                }));
  }

  private JsonNode exchangeOnce(
      String token,
      String method,
      String path,
      String body,
      String key,
      boolean optional,
      String pageKey,
      Optional<Validators> validators) {
    var request =
        client
            .method(HttpMethod.valueOf(method))
            .uri(URI.create(properties.apiBaseUrl().toString().replaceAll("/+$", "") + path))
            .headers(
                h -> {
                  h.setBearerAuth(token);
                  h.set(HttpHeaders.ACCEPT, GitHubHttp.ACCEPT_JSON);
                  h.set(GitHubHttp.API_VERSION_HEADER, GitHubHttp.API_VERSION);
                  validators.ifPresent(
                      v -> {
                        if (v.etag() != null) {
                          h.set(HttpHeaders.IF_NONE_MATCH, v.etag());
                        }
                        if (v.lastModified() != null) {
                          h.set(HttpHeaders.IF_MODIFIED_SINCE, v.lastModified());
                        }
                      });
                })
            .contentType(MediaType.APPLICATION_JSON);
    if (body != null) {
      request.body(body);
    }
    return request.exchange(
        (sent, response) -> conditional.read(pageKey, response, key, optional));
  }

  private static String scopePrefix(String origin, JobRequest job) {
    String context =
        job.authorization() == null
            ? "legacy"
            : String.valueOf(job.authorization().context());
    String credential =
        job.authorization() == null
            ? "legacy"
            : String.valueOf(job.authorization().credentialRef());
    return origin + "|" + context + "|" + credential + "|";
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
