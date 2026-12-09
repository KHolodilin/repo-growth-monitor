package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialCache;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.util.GitHubHttp;
import com.kholodilin.collector.util.HttpClients;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

/** GitHub HTTP observation fetch and response projection. No local storage. */
@RequiredArgsConstructor
public final class GitHubSourceReader {
  private final CredentialCache cache;
  private final CredentialSettings credentials;
  private final ExecutionSettings properties;
  private final LocalGitHubPacer pacer;
  private final RestClient client;
  private final JsonMapper json;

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
    var limiter =
        new GitHubRequestLimiter(
            trustedOrigin,
            job,
            resource,
            credentials,
            pacer,
            properties.requestTimeout().multipliedBy(2).plusSeconds(2));
    var exchange =
        new GitHubResponseExchange(properties, json, new GitHubJsonProjector(json), limiter);
    var requests = new CredentialedGitHubRequest(cache, limiter);
    return requests.execute(
        trustedOrigin,
        job,
        token -> {
          var request =
              client
                  .method(HttpMethod.valueOf(method))
                  .uri(URI.create(properties.apiBaseUrl().toString().replaceAll("/+$", "") + path))
                  .headers(h -> {
                    h.setBearerAuth(token);
                    h.set(HttpHeaders.ACCEPT, GitHubHttp.ACCEPT_JSON);
                    h.set(GitHubHttp.API_VERSION_HEADER, GitHubHttp.API_VERSION);
                  })
                  .contentType(MediaType.APPLICATION_JSON);
          if (body != null) {
            request.body(body);
          }
          return request.exchange((sent, response) -> exchange.read(response, key, optional));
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
