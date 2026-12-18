package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubRequestFailureException;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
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
  static final String PUBLIC_BOT_REF = "public:bot";
  static final String ANONYMOUS_REF = "public:anonymous";

  private final LocalGitHubPacer pacer;
  private final GitHubBudgetClient budget;
  private final ExecutionSettings execution;
  private final Clock clock;

  /** Local pace hold plus durable grant; caller activates the shared permit. */
  public record Acquired(GitHubBudgetGrant grant, CredentialedGitHubRequest.Permit local) {}

  public Acquired acquire(String origin, JobRequest job, String resource, GitHubQuotaKey key) {
    validate(origin, job, key);
    // Access-check probes may charge the system classification identity while still resolving
    // the assignment credential for the PAT (TZ §6.1).
    String override =
        QuotaIdentityPolicy.isSystemSharedIdentity(key.quotaIdentity())
            ? key.quotaIdentity()
            : null;
    return acquireInternal(origin, job, resource, key, override);
  }

  /**
   * Acquires a permit charged to a verified public/anonymous principal (TZ §5 / §6.1). {@code
   * quotaIdentity} must be allowlisted on the RGM budget controller.
   */
  public Acquired acquirePublic(
      String origin, JobRequest job, String resource, GitHubQuotaKey key, String quotaIdentity) {
    if (!origin.equals(key.origin())) {
      throw new CredentialUnavailableException();
    }
    if (quotaIdentity == null || quotaIdentity.isBlank()) {
      throw new CredentialUnavailableException();
    }
    if (!PUBLIC_BOT_REF.equals(key.credentialRef()) && !ANONYMOUS_REF.equals(key.credentialRef())) {
      throw new CredentialUnavailableException();
    }
    return acquireInternal(origin, job, resource, key, quotaIdentity);
  }

  private Acquired acquireInternal(
      String origin, JobRequest job, String resource, GitHubQuotaKey key, String quotaIdentity) {
    var local =
        pacer
            .tryAcquire(origin + ":" + key.quotaIdentity(), resource)
            .orElseThrow(() -> {
              log.warn(
                  "GitHub local pace denied origin={} resource={} quotaIdentity={}",
                  origin,
                  resource,
                  key.quotaIdentity());
              return new GitHubRateLimitedException(
                  clock
                      .instant()
                      .plus(pacer.denialWait(origin + ":" + key.quotaIdentity(), resource)));
            });
    try {
      GitHubBudgetGrant grant = requestGrant(origin, job, resource, quotaIdentity);
      requireUsable(grant);
      log.debug(
          "GitHub budget acquire grant origin={} resource={} quotaIdentity={} permitId={} leasedUntil={}",
          origin,
          resource,
          key.quotaIdentity(),
          grant.permitId(),
          grant.leasedUntil());
      return new Acquired(grant, local);
    } catch (RuntimeException error) {
      local.close();
      if (error instanceof GitHubRateLimitedException limited) {
        log.debug(
            "GitHub budget acquire wait origin={} resource={} quotaIdentity={} retryAt={}",
            origin,
            resource,
            key.quotaIdentity(),
            limited.retryAt());
        throw error;
      }
      if (error instanceof GitHubRequestFailureException failure) {
        log.warn(
            "GitHub durable grant denied origin={} resource={} status={}",
            origin,
            resource,
            failure.status());
        log.debug(
            "GitHub budget acquire deny origin={} resource={} quotaIdentity={} status={}",
            origin,
            resource,
            key.quotaIdentity(),
            failure.status());
        throw failure;
      }
      if (error instanceof CredentialUnavailableException unavailable) {
        log.debug(
            "GitHub budget acquire deny origin={} resource={} quotaIdentity={} code={}",
            origin,
            resource,
            key.quotaIdentity(),
            unavailable.code());
        throw unavailable;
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

  private GitHubBudgetGrant requestGrant(
      String origin, JobRequest job, String resource, String quotaIdentity) {
    // One id per physical HTTP call. Retries of this acquire reuse it; the next call must not.
    UUID requestId = UUID.randomUUID();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("requestId", requestId);
    body.put(
        "assignment",
        new CredentialRequest(CollectorProtocol.VERSION, job.jobId(), job.attemptId()));
    body.put("resource", resource);
    if (quotaIdentity != null) {
      body.put("quotaIdentity", quotaIdentity);
    }
    CredentialUnavailableException last = null;
    for (int attempt = 0; attempt < 3; attempt++) {
      try {
        return budget.post(origin, "acquire", body, GitHubBudgetGrant.class);
      } catch (CredentialUnavailableException unavailable) {
        last = unavailable;
        log.warn(
            "GitHub durable grant transport failed origin={} resource={} attempt={} requestId={}",
            origin,
            resource,
            attempt + 1,
            requestId);
      }
    }
    throw last == null ? new CredentialUnavailableException() : last;
  }

  private void requireUsable(GitHubBudgetGrant grant) {
    Duration required = execution.requestTimeout().multipliedBy(2).plusSeconds(2);
    Instant now = clock.instant();
    if (grant == null
        || grant.permitId() == null
        || grant.leasedUntil() == null
        || !grant.leasedUntil().isAfter(now.plus(required))) {
      Instant retry =
          grant == null || grant.retryAt() == null ? now.plusSeconds(30) : grant.retryAt();
      log.debug(
          "GitHub budget acquire wait usable=false permitId={} retryAt={}",
          grant == null ? null : grant.permitId(),
          retry);
      throw new GitHubRateLimitedException(retry);
    }
  }
}
