package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.CredentialUnavailableException;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.http.HttpStatus;

/** Acquires one durable shared GitHub permit for an actual HTTP request. */
final class GitHubPermitAcquirer {
  @FunctionalInterface
  interface Activator {
    CredentialedGitHubRequest.Permit activate(
        GitHubRequestLimiter.Grant grant, CredentialedGitHubRequest.Permit local);
  }

  private final String origin;
  private final String resource;
  private final JobRequest job;
  private final LocalGitHubPacer pacer;
  private final Duration requiredRequestTime;
  private final BiFunction<String, Object, GitHubRequestLimiter.Grant> post;
  private final Activator activate;
  private final Runnable assertIdle;

  GitHubPermitAcquirer(
      String origin,
      JobRequest job,
      String resource,
      LocalGitHubPacer pacer,
      Duration requiredRequestTime,
      BiFunction<String, Object, GitHubRequestLimiter.Grant> post,
      Activator activate,
      Runnable assertIdle) {
    this.origin = origin;
    this.job = job;
    this.resource = resource;
    this.pacer = pacer;
    this.requiredRequestTime = requiredRequestTime;
    this.post = post;
    this.activate = activate;
    this.assertIdle = assertIdle;
  }

  CredentialedGitHubRequest.Permit acquire(CredentialedGitHubRequest.QuotaKey key) {
    validate(key);
    assertIdle.run();
    var local =
        pacer
            .tryAcquire(origin + ":" + key.quotaIdentity(), resource)
            .orElseThrow(() ->
                new CredentialedGitHubRequest.Failure(
                    HttpStatus.TOO_MANY_REQUESTS.value(), Instant.now().plusSeconds(3)));
    try {
      GitHubRequestLimiter.Grant grant = requestGrant();
      requireUsable(grant);
      return activate.activate(grant, local);
    } catch (RuntimeException error) {
      local.close();
      if (error instanceof CredentialedGitHubRequest.Failure failure) {
        throw failure;
      }
      throw new CredentialedGitHubRequest.Failure(
          HttpStatus.SERVICE_UNAVAILABLE.value(), Instant.now().plusSeconds(30));
    }
  }

  private void validate(CredentialedGitHubRequest.QuotaKey key) {
    if (!origin.equals(key.origin())
        || job.authorization() == null
        || !job.authorization().credentialRef().equals(key.credentialRef())) {
      throw new CredentialUnavailableException();
    }
  }

  private GitHubRequestLimiter.Grant requestGrant() {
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

  private void requireUsable(GitHubRequestLimiter.Grant grant) {
    if (grant == null
        || grant.permitId() == null
        || grant.leasedUntil() == null
        || !grant.leasedUntil().isAfter(Instant.now().plus(requiredRequestTime))) {
      throw new CredentialedGitHubRequest.Failure(
          HttpStatus.TOO_MANY_REQUESTS.value(),
          grant == null ? Instant.now().plusSeconds(30) : grant.retryAt());
    }
  }
}
