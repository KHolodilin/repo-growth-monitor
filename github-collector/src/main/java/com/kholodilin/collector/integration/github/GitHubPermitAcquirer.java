package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.GitHubRequestFailureException;
import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubQuotaKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** Acquires one durable shared GitHub permit for an actual HTTP request. */
@RequiredArgsConstructor
final class GitHubPermitAcquirer {
  @FunctionalInterface
  interface Activator {
    CredentialedGitHubRequest.Permit activate(
        GitHubBudgetGrant grant, CredentialedGitHubRequest.Permit local);
  }

  private final String origin;
  private final JobRequest job;
  private final String resource;
  private final LocalGitHubPacer pacer;
  private final Duration requiredRequestTime;
  private final BiFunction<String, Object, GitHubBudgetGrant> post;
  private final Activator activate;
  private final Runnable assertIdle;

  CredentialedGitHubRequest.Permit acquire(GitHubQuotaKey key) {
    validate(key);
    assertIdle.run();
    var local =
        pacer
            .tryAcquire(origin + ":" + key.quotaIdentity(), resource)
            .orElseThrow(() ->
                new GitHubRequestFailureException(
                    HttpStatus.TOO_MANY_REQUESTS.value(), Instant.now().plusSeconds(3)));
    try {
      GitHubBudgetGrant grant = requestGrant();
      requireUsable(grant);
      return activate.activate(grant, local);
    } catch (RuntimeException error) {
      local.close();
      if (error instanceof GitHubRequestFailureException failure) {
        throw failure;
      }
      throw new GitHubRequestFailureException(
          HttpStatus.SERVICE_UNAVAILABLE.value(), Instant.now().plusSeconds(30));
    }
  }

  private void validate(GitHubQuotaKey key) {
    if (!origin.equals(key.origin())
        || job.authorization() == null
        || !job.authorization().credentialRef().equals(key.credentialRef())) {
      throw new CredentialUnavailableException();
    }
  }

  private GitHubBudgetGrant requestGrant() {
    return post.apply(
        "acquire",
        Map.of(
            "requestId",
            UUID.randomUUID(),
            "assignment",
            new CredentialRequest(CollectorProtocol.VERSION, job.jobId(), job.attemptId()),
            "resource",
            resource));
  }

  private void requireUsable(GitHubBudgetGrant grant) {
    if (grant == null
        || grant.permitId() == null
        || grant.leasedUntil() == null
        || !grant.leasedUntil().isAfter(Instant.now().plus(requiredRequestTime))) {
      throw new GitHubRequestFailureException(
          HttpStatus.TOO_MANY_REQUESTS.value(),
          grant == null ? Instant.now().plusSeconds(30) : grant.retryAt());
    }
  }
}
