package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.CredentialCache;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.ExecutionSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Wires per-fetch GitHub request collaborators (limiter / exchange / credentialed request). Singletons
 * are injected; request-scoped objects are constructed here, not in {@link GitHubSourceReader}.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubRequestSessionFactory {
  private final CredentialCache cache;
  private final LocalGitHubPacer pacer;
  private final CredentialSettings credentials;
  private final ExecutionSettings execution;
  private final GitHubJsonProjector projector;
  private final JsonMapper json;

  public Session open(String origin, JobRequest job, String resource) {
    GitHubRequestLimiter limiter =
        new GitHubRequestLimiter(
            origin,
            job,
            resource,
            credentials,
            pacer,
            execution.requestTimeout().multipliedBy(2).plusSeconds(2));
    GitHubResponseExchange exchange =
        new GitHubResponseExchange(execution, json, projector, limiter);
    CredentialedGitHubRequest requests = new CredentialedGitHubRequest(cache, limiter);
    return new Session(requests, exchange);
  }

  /** Per-fetch session holding the limiter-backed request primitives. */
  public record Session(CredentialedGitHubRequest requests, GitHubResponseExchange exchange) {}
}
