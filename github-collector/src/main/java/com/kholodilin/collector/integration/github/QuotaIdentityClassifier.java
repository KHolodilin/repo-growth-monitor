package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.configuration.CollectorRestClientConfiguration;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.QuotaBucketRegistry;
import com.kholodilin.collector.integration.credentials.QuotaIdentityResolver;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubRequestFailureException;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Resolves an unknown credential into {@code github:user:{id}} via one {@code GET /user} charged to
 * the shared classification budget. Ordinary Collect must classify then proceed — never soft-defer
 * forever on an unclassified bucket.
 */
@Slf4j
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class QuotaIdentityClassifier implements QuotaIdentityResolver {
  private final QuotaBucketRegistry registry;
  private final GitHubBudgetClient budget;
  private final LocalGitHubPacer pacer;
  private final ExecutionSettings execution;
  private final Clock clock;
  private final JsonMapper json;
  private final RestClient client;
  private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();

  public QuotaIdentityClassifier(
      QuotaBucketRegistry registry,
      GitHubBudgetClient budget,
      LocalGitHubPacer pacer,
      ExecutionSettings execution,
      Clock clock,
      JsonMapper json,
      @Qualifier(CollectorRestClientConfiguration.GITHUB_API_REST_CLIENT) RestClient client) {
    this.registry = registry;
    this.budget = budget;
    this.pacer = pacer;
    this.execution = execution;
    this.clock = clock;
    this.json = json;
    this.client = client;
  }

  public String ensure(
      String origin, JobRequest job, String credentialRef, String credentialVersion, String token) {
    return registry
        .find(credentialRef, credentialVersion)
        .orElseGet(() -> classifyLocked(origin, job, credentialRef, credentialVersion, token));
  }

  private String classifyLocked(
      String origin, JobRequest job, String credentialRef, String credentialVersion, String token) {
    Object lock =
        locks.computeIfAbsent(credentialRef + '\u0000' + credentialVersion, k -> new Object());
    synchronized (lock) {
      return registry
          .find(credentialRef, credentialVersion)
          .orElseGet(() -> classifyOnce(origin, job, credentialRef, credentialVersion, token));
    }
  }

  private String classifyOnce(
      String origin, JobRequest job, String credentialRef, String credentialVersion, String token) {
    String paceKey = origin + ":" + QuotaIdentityPolicy.SHARED_CLASSIFICATION;
    var local =
        pacer
            .tryAcquire(paceKey, "core")
            .orElseThrow(() ->
                new GitHubRateLimitedException(
                    clock.instant().plus(pacer.denialWait(paceKey, "core"))));
    GitHubBudgetGrant grant = null;
    try {
      grant = openClassificationPermit(origin, job.attemptId());
      long userId = fetchUserId(token);
      String identity = QuotaIdentityPolicy.forUser(userId);
      registry.put(credentialRef, credentialVersion, identity);
      report(origin, grant.permitId(), 200, null, null, null);
      log.info(
          "Quota identity classified credentialRef={} version={} identity={}",
          credentialRef,
          credentialVersion,
          identity);
      return identity;
    } catch (GitHubRateLimitedException
        | CredentialUnavailableException
        | GitHubRequestFailureException error) {
      reportKnownFailure(origin, grant, error);
      throw error;
    } catch (RuntimeException error) {
      reportUnknownFailure(origin, grant);
      throw new GitHubRequestFailureException(
          HttpStatus.SERVICE_UNAVAILABLE.value(), clock.instant().plusSeconds(30));
    } finally {
      local.close();
    }
  }

  private GitHubBudgetGrant openClassificationPermit(String origin, UUID attemptId) {
    GitHubBudgetGrant grant =
        budget.acquire(
            origin,
            UUID.randomUUID(),
            attemptId,
            "core",
            QuotaIdentityPolicy.SHARED_CLASSIFICATION);
    try {
      requireUsable(grant);
      GitHubBudgetClient.BeginSendOutcome begin = budget.beginSend(origin, grant.permitId());
      if (!begin.allowed()) {
        Instant when = begin.retryAt() != null ? begin.retryAt() : clock.instant().plusSeconds(1);
        throw new GitHubRateLimitedException(when);
      }
      return grant;
    } catch (GitHubRateLimitedException error) {
      if (grant.permitId() != null) {
        report(origin, grant.permitId(), 429, null, null, error.retryAt());
      }
      throw error;
    }
  }

  private void reportKnownFailure(String origin, GitHubBudgetGrant grant, RuntimeException error) {
    if (grant == null || grant.permitId() == null) {
      return;
    }
    int status = error instanceof GitHubRequestFailureException failure ? failure.status() : 0;
    Instant retry = error instanceof GitHubRateLimitedException limited ? limited.retryAt() : null;
    report(origin, grant.permitId(), status == 0 ? 429 : status, null, null, retry);
  }

  private void reportUnknownFailure(String origin, GitHubBudgetGrant grant) {
    if (grant == null || grant.permitId() == null) {
      return;
    }
    report(origin, grant.permitId(), 500, null, null, clock.instant().plusSeconds(30));
  }

  private long fetchUserId(String token) {
    return client
        .get()
        .uri(execution.apiBaseUrl().resolve("/user"))
        .headers(h -> {
          h.setBearerAuth(token);
          h.setAccept(List.of(MediaType.APPLICATION_JSON));
        })
        .exchange((request, response) -> {
          int status = response.getStatusCode().value();
          if (status == 401 || status == 403) {
            throw new GitHubRequestFailureException(status);
          }
          if (!response.getStatusCode().is2xxSuccessful()) {
            throw new GitHubRequestFailureException(status, clock.instant().plusSeconds(30));
          }
          JsonNode body = json.readTree(response.getBody().readAllBytes());
          JsonNode id = body.get("id");
          if (id == null || !id.isNumber() || id.asLong() <= 0) {
            throw new GitHubRequestFailureException(502);
          }
          return id.asLong();
        });
  }

  private void report(
      String origin, UUID permitId, int status, Long remaining, Instant reset, Instant retry) {
    GitHubActivePermit permit =
        new GitHubActivePermit(permitId, () -> {}, (id, active) -> {}, () -> {});
    permit.status = status;
    permit.remaining = remaining;
    permit.reset = reset;
    permit.retry = retry;
    budget.report(origin, permitId, permit);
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
      throw new GitHubRateLimitedException(retry);
    }
  }
}
