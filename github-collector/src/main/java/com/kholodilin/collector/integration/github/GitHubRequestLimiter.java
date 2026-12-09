package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.util.HttpClients;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * Per-task adapter: local pacing plus one durable cross-node grant for every actual HTTP request.
 */
public final class GitHubRequestLimiter implements CredentialedGitHubRequest.RequestGate {
  private final CredentialSettings.Origin authority;
  private final RestClient client;
  private final ThreadLocal<GitHubActivePermit> active = new ThreadLocal<>();
  private final GitHubPermitAcquirer acquirer;
  private final GitHubRateLimitObserver observer;

  public GitHubRequestLimiter(
      String origin,
      JobRequest job,
      String resource,
      CredentialSettings settings,
      LocalGitHubPacer pacer) {
    this(
        origin,
        job,
        resource,
        settings,
        pacer,
        settings.connectTimeout().plus(settings.readTimeout()).plusSeconds(2));
  }

  public GitHubRequestLimiter(
      String origin,
      JobRequest job,
      String resource,
      CredentialSettings settings,
      LocalGitHubPacer pacer,
      Duration requiredRequestTime) {
    if (!Set.of("core", "search", "graphql").contains(resource)) {
      throw new IllegalArgumentException("Unsupported GitHub resource");
    }
    authority =
        settings.origins().stream()
            .filter(o -> o.origin().equals(origin))
            .findFirst()
            .orElseThrow(CredentialUnavailableException::new);
    client = HttpClients.noRedirect(settings.connectTimeout(), settings.readTimeout());
    observer = new GitHubRateLimitObserver(resource);
    acquirer =
        new GitHubPermitAcquirer(
            origin,
            job,
            resource,
            pacer,
            requiredRequestTime,
            (action, body) -> post(action, body, GitHubBudgetGrant.class),
            this::activate,
            this::assertIdle);
  }

  @Override
  public CredentialedGitHubRequest.Permit acquire(GitHubQuotaKey key) {
    return acquirer.acquire(key);
  }

  /**
   * Called by the GitHub transport before its response body is decoded. Headers/body never enter
   * exceptions.
   */
  public void observe(int status, HttpHeaders headers) {
    GitHubActivePermit permit = active.get();
    if (permit == null) {
      throw new IllegalStateException("A GitHub response requires an active shared permit");
    }
    observer.observe(permit, status, headers);
  }

  private void assertIdle() {
    if (active.get() != null) {
      throw new IllegalStateException("Nested GitHub permits are forbidden");
    }
  }

  private CredentialedGitHubRequest.Permit activate(
      GitHubBudgetGrant grant, CredentialedGitHubRequest.Permit local) {
    GitHubActivePermit permit =
        new GitHubActivePermit(grant.permitId(), local, this::report, () -> active.remove());
    active.set(permit);
    return permit;
  }

  private void report(UUID permitId, GitHubActivePermit permit) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("permitId", permitId);
    body.put("status", permit.status);
    body.put("remaining", permit.remaining);
    body.put("resetAt", permit.reset);
    body.put("retryAt", permit.retry);
    try {
      post("report", body, Void.class);
    } catch (RuntimeException unavailable) {
      // Durable permit expiry remains conservative; no fresh local budget is minted.
      Objects.requireNonNull(unavailable);
    }
  }

  private <T> T post(String action, Object body, Class<T> type) {
    try {
      return client
          .post()
          .uri(
              authority.endpoint().toString().replaceAll("/+$", "")
                  + "/internal/v1/github-budget/"
                  + action)
          .headers(h -> h.setBearerAuth(authority.serviceToken()))
          .contentType(MediaType.APPLICATION_JSON)
          .body(body)
          .exchange((request, response) -> {
            if (!response.getStatusCode().is2xxSuccessful()) {
              throw new CredentialUnavailableException();
            }
            return type == Void.class ? null : response.bodyTo(type);
          });
    } catch (RuntimeException error) {
      throw new CredentialUnavailableException();
    }
  }
}
