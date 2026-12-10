package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.GitHubRequestFailureException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Acquires one durable shared GitHub permit for an actual HTTP request. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubPermitAcquirer {
  private final LocalGitHubPacer pacer;
  private final GitHubBudgetClient budget;
  private final ExecutionSettings execution;
  private final Clock clock;

  /** Local pace hold plus durable grant; caller activates the shared permit. */
  public record Acquired(GitHubBudgetGrant grant, CredentialedGitHubRequest.Permit local) {}

  public Acquired acquire(String origin, JobRequest job, String resource, GitHubQuotaKey key) {
    validate(origin, job, key);
    var local =
        pacer
            .tryAcquire(origin + ":" + key.quotaIdentity(), resource)
            .orElseThrow(() -> {
              log.warn(
                  "GitHub local pace denied origin={} resource={} quotaIdentity={}",
                  origin,
                  resource,
                  key.quotaIdentity());
              return new GitHubRequestFailureException(
                  HttpStatus.TOO_MANY_REQUESTS.value(), clock.instant().plusSeconds(3));
            });
    try {
      GitHubBudgetGrant grant = requestGrant(origin, job, resource);
      requireUsable(grant);
      return new Acquired(grant, local);
    } catch (RuntimeException error) {
      local.close();
      if (error instanceof GitHubRequestFailureException failure) {
        log.warn(
            "GitHub durable grant denied origin={} resource={} status={}",
            origin,
            resource,
            failure.status());
        throw failure;
      }
      log.error("GitHub durable grant failed origin={} resource={}", origin, resource, error);
      throw new GitHubRequestFailureException(
          HttpStatus.SERVICE_UNAVAILABLE.value(), clock.instant().plusSeconds(30));
    }
  }

  private void validate(String origin, JobRequest job, GitHubQuotaKey key) {
    if (!origin.equals(key.origin())
        || job.authorization() == null
        || !job.authorization().credentialRef().equals(key.credentialRef())) {
      log.warn(
          "GitHub permit denied: quota key mismatch origin={} credentialRef={} scoped={}",
          origin,
          key.credentialRef(),
          job.authorization() != null);
      throw new CredentialUnavailableException();
    }
  }

  private GitHubBudgetGrant requestGrant(String origin, JobRequest job, String resource) {
    return budget.post(
        origin,
        "acquire",
        Map.of(
            "requestId",
            UUID.randomUUID(),
            "assignment",
            new CredentialRequest(CollectorProtocol.VERSION, job.jobId(), job.attemptId()),
            "resource",
            resource),
        GitHubBudgetGrant.class);
  }

  private void requireUsable(GitHubBudgetGrant grant) {
    Duration required = execution.requestTimeout().multipliedBy(2).plusSeconds(2);
    Instant now = clock.instant();
    if (grant == null
        || grant.permitId() == null
        || grant.leasedUntil() == null
        || !grant.leasedUntil().isAfter(now.plus(required))) {
      throw new GitHubRequestFailureException(
          HttpStatus.TOO_MANY_REQUESTS.value(),
          grant == null ? now.plusSeconds(30) : grant.retryAt());
    }
  }
}
