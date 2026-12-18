package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.BindingMissingException;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubRequestFailureException;
import com.kholodilin.collector.model.GitHubRequestScope;
import com.kholodilin.collector.model.WorkQueue;
import com.kholodilin.collector.util.HttpSlotFairScheduler;
import com.kholodilin.collector.util.WorkQueueContext;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * Shared GitHub request gate: local pacing plus one durable cross-node grant per HTTP call. Request
 * scope (origin/job/resource) is bound for the duration of {@link #withRequest}.
 */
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
public final class GitHubRequestLimiter implements CredentialedGitHubRequest.RequestGate {
  private final GitHubPermitAcquirer acquirer;
  private final GitHubRateLimitObserver observer;
  private final GitHubBudgetClient budget;

  /** Process-local fair HTTP slot rotation; not a Spring bean. */
  private final HttpSlotFairScheduler httpSlots = new HttpSlotFairScheduler();

  private final ThreadLocal<GitHubRequestScope> scope = new ThreadLocal<>();
  private final ThreadLocal<GitHubActivePermit> active = new ThreadLocal<>();

  public <T> T withRequest(String origin, JobRequest job, String resource, Supplier<T> work) {
    Objects.requireNonNull(origin, "origin");
    Objects.requireNonNull(job, "job");
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(work, "work");
    if (!Set.of("core", "search", "graphql").contains(resource)) {
      log.warn("GitHub request denied: unsupported resource={} origin={}", resource, origin);
      throw new IllegalArgumentException("Unsupported GitHub resource");
    }
    try {
      budget.authority(origin);
    } catch (CredentialUnavailableException unavailable) {
      log.warn("GitHub request denied: unknown budget origin={}", origin);
      throw unavailable;
    }
    if (scope.get() != null) {
      log.error(
          "GitHub request denied: nested request scope origin={} resource={}", origin, resource);
      throw new IllegalStateException("Nested GitHub request scopes are forbidden");
    }
    scope.set(new GitHubRequestScope(origin, job, resource));
    try {
      return work.get();
    } finally {
      scope.remove();
    }
  }

  @Override
  public CredentialedGitHubRequest.Permit acquire(GitHubQuotaKey key) {
    GitHubRequestScope current = requireScope();
    assertIdle();
    WorkQueue lane = WorkQueueContext.get();
    if (lane != null) {
      try {
        httpSlots.acquire(lane);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        throw new GitHubRequestFailureException(
            org.springframework.http.HttpStatus.TOO_MANY_REQUESTS.value());
      }
    }
    try {
      GitHubPermitAcquirer.Acquired acquired =
          acquirer.acquire(current.origin(), current.job(), current.resource(), key);
      return activate(acquired.grant(), acquired.local());
    } catch (GitHubRequestFailureException
        | CredentialUnavailableException
        | BindingMissingException denied) {
      log.warn(
          "GitHub permit acquire denied origin={} resource={} credentialRef={} reason={}",
          current.origin(),
          current.resource(),
          key.credentialRef(),
          denied.toString());
      throw denied;
    } catch (RuntimeException error) {
      log.error(
          "GitHub permit acquire failed origin={} resource={} credentialRef={}",
          current.origin(),
          current.resource(),
          key.credentialRef(),
          error);
      throw error;
    }
  }

  /**
   * Called by the GitHub transport before its response body is decoded. Headers/body never enter
   * exceptions.
   */
  public void observe(int status, HttpHeaders headers) {
    GitHubRequestScope current = requireScope();
    GitHubActivePermit permit = active.get();
    if (permit == null) {
      log.error("GitHub observe denied: no active shared permit status={}", status);
      throw new IllegalStateException("A GitHub response requires an active shared permit");
    }
    observer.observe(current.resource(), permit, status, headers);
  }

  /** Records the GraphQL point cost observed on this physical call. */
  public void noteCost(Long cost) {
    GitHubActivePermit permit = active.get();
    if (permit != null && cost != null && cost > 0) {
      permit.cost = cost;
    }
  }

  private void assertIdle() {
    if (active.get() != null) {
      log.error("GitHub permit acquire denied: nested permit while another is active");
      throw new IllegalStateException("Nested GitHub permits are forbidden");
    }
  }

  /**
   * Activates a public-bot / anonymous grant already acquired outside {@link #acquire} (TZ §5).
   * Must run inside {@link #withRequest}.
   */
  public CredentialedGitHubRequest.Permit activatePublicPermit(
      GitHubPermitAcquirer.Acquired acquired) {
    Objects.requireNonNull(acquired, "acquired");
    assertIdle();
    return activate(acquired.grant(), acquired.local());
  }

  private CredentialedGitHubRequest.Permit activate(
      GitHubBudgetGrant grant, CredentialedGitHubRequest.Permit local) {
    String origin = requireScope().origin();
    // TZ §6.2 — atomic beginSend immediately before transport; a newer ban voids the grant.
    GitHubBudgetClient.BeginSendOutcome decision = budget.beginSend(origin, grant.permitId());
    if (!decision.allowed()) {
      local.close();
      Instant when = decision.retryAt() != null ? decision.retryAt() : Instant.now().plusSeconds(1);
      throw new GitHubRateLimitedException(when);
    }
    GitHubActivePermit permit =
        new GitHubActivePermit(
            grant.permitId(),
            local,
            (id, activePermit) -> report(origin, id, activePermit),
            () -> active.remove());
    active.set(permit);
    return permit;
  }

  private void report(String origin, UUID permitId, GitHubActivePermit permit) {
    budget.report(origin, permitId, permit);
  }

  private GitHubRequestScope requireScope() {
    GitHubRequestScope current = scope.get();
    if (current == null) {
      log.error("GitHub request denied: request scope is not bound");
      throw new IllegalStateException("GitHub request scope is not bound");
    }
    return current;
  }
}
