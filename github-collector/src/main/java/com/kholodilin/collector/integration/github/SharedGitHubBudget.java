package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubBudgetSettings;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Process-local GitHub rate-limit budget. Lease/token resolution stays on the backend vault; this
 * component owns buckets and pacing for one collector JVM.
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
public final class SharedGitHubBudget {
  static final String SHARED_SEARCH = "github:shared:search";

  public record Acquisition(
      UUID requestId, UUID attemptId, String resource, String quotaIdentity) {}

  public record Report(
      UUID permitId, int status, Long remaining, Instant resetAt, Instant retryAt, Long cost) {
    public Report(UUID permitId, int status, Long remaining, Instant resetAt, Instant retryAt) {
      this(permitId, status, remaining, resetAt, retryAt, null);
    }
  }

  public record BeginDecision(boolean allowed, Instant retryAt) {}

  record BudgetKey(String identity, String resource) {}

  static final class BudgetState {
    long remaining;
    Instant resetAt;
    Instant nextRequestAt;
    Instant cooldownUntil;
    long banGeneration;
    Instant observedResetAt;
  }

  static final class PermitState {
    final UUID permitId;
    final String identity;
    final String node;
    final UUID attemptId;
    final String resource;
    final Instant leasedUntil;
    final long banGeneration;
    Instant sendStartedAt;
    boolean receipt;

    PermitState(
        UUID permitId,
        String identity,
        String node,
        UUID attemptId,
        String resource,
        Instant leasedUntil,
        long banGeneration) {
      this.permitId = permitId;
      this.identity = identity;
      this.node = node;
      this.attemptId = attemptId;
      this.resource = resource;
      this.leasedUntil = leasedUntil;
      this.banGeneration = banGeneration;
    }
  }

  private final GitHubBudgetSettings settings;
  private final Clock clock;
  private final LocalGitHubBudgetState state;

  public SharedGitHubBudget(GitHubBudgetSettings settings, Clock clock) {
    this.settings = settings;
    this.clock = clock;
    this.state = new LocalGitHubBudgetState(settings, clock);
  }

  public GitHubBudgetGrant acquire(String node, Acquisition request) {
    Objects.requireNonNull(node, "node");
    Objects.requireNonNull(request, "request");
    if (request.requestId() == null
        || request.attemptId() == null
        || !Set.of("core", "search", "graphql").contains(request.resource())) {
      throw new IllegalArgumentException("Invalid quota request");
    }
    String identity = requireChargeableIdentity(request.quotaIdentity());
    synchronized (state.lockFor(identity)) {
      Instant now = clock.instant();
      GitHubBudgetGrant replay = state.replay(node, identity, request, now);
      if (replay != null) {
        return replay;
      }
      return state.tryDeferOrGrant(node, identity, request, now);
    }
  }

  public boolean report(String node, Report report) {
    Objects.requireNonNull(node, "node");
    Objects.requireNonNull(report, "report");
    return state.report(node, report);
  }

  public BeginDecision beginSendDecision(String node, UUID permitId) {
    Objects.requireNonNull(node, "node");
    Objects.requireNonNull(permitId, "permitId");
    return state.beginSendDecision(node, permitId);
  }

  private String requireChargeableIdentity(String identity) {
    if (identity == null || identity.isBlank()) {
      throw new CredentialUnavailableException(CredentialUnavailableException.BUDGET_DENIED);
    }
    if (QuotaIdentityPolicy.isSystemSharedIdentity(identity) || SHARED_SEARCH.equals(identity)) {
      return identity;
    }
    if (settings.allowsPublicIdentity(identity)) {
      return identity;
    }
    if (QuotaIdentityPolicy.allowsIndependentBudget(identity)) {
      return identity;
    }
    throw new CredentialUnavailableException(CredentialUnavailableException.BUDGET_DENIED);
  }
}
