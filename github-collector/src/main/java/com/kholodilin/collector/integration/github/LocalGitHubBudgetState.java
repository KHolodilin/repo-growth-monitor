package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubBudgetSettings;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** Acquire / replay path for the in-process GitHub budget ledger. */
final class LocalGitHubBudgetState {
  private final GitHubBudgetSettings settings;
  private final LocalGitHubBudgetMaps maps;
  private final LocalGitHubBudgetTraffic traffic;

  LocalGitHubBudgetState(GitHubBudgetSettings settings, Clock clock) {
    this.settings = settings;
    this.maps = new LocalGitHubBudgetMaps();
    this.traffic = new LocalGitHubBudgetTraffic(settings, clock, maps);
  }

  Object lockFor(String identity) {
    return maps.lockFor(identity);
  }

  GitHubBudgetGrant replay(
      String node, String identity, SharedGitHubBudget.Acquisition request, Instant now) {
    SharedGitHubBudget.PermitState previous = maps.permits.get(request.requestId());
    if (previous == null) {
      return null;
    }
    if (!node.equals(previous.node)
        || !request.attemptId().equals(previous.attemptId)
        || !identity.equals(previous.identity)
        || !request.resource().equals(previous.resource)) {
      throw new IllegalArgumentException("Permit identity conflict");
    }
    Instant until = previous.leasedUntil;
    return new GitHubBudgetGrant(request.requestId(), until, until.isAfter(now) ? null : until);
  }

  GitHubBudgetGrant tryDeferOrGrant(
      String node, String identity, SharedGitHubBudget.Acquisition request, Instant now) {
    boolean search = "search".equals(request.resource());
    long ceiling = ceiling(identity, request.resource());
    long window = search ? 60 : 3600;
    SharedGitHubBudget.BudgetState budget =
        traffic.ensure(identity, request.resource(), ceiling, now.plusSeconds(window), now);
    Instant reset = budget.resetAt;
    long remaining = budget.remaining;
    boolean windowRolled = !reset.isAfter(now);
    if (windowRolled) {
      remaining = ceiling;
      reset = now.plusSeconds(window);
    }
    Instant retry = nextRetry(identity, budget, search, remaining, reset, now, request.resource());
    if (shouldDeferForReserve(retry, now, search, remaining, request.resource())) {
      return new GitHubBudgetGrant(null, null, retry);
    }
    if (shouldDeferForCooldown(retry, now, budget)) {
      return new GitHubBudgetGrant(null, null, retry);
    }
    return grant(node, identity, request, remaining, reset, window, now, windowRolled, ceiling);
  }

  boolean report(String node, SharedGitHubBudget.Report report) {
    return traffic.report(node, report);
  }

  SharedGitHubBudget.BeginDecision beginSendDecision(String node, UUID permitId) {
    return traffic.beginSendDecision(node, permitId);
  }

  private boolean shouldDeferForReserve(
      Instant retry, Instant now, boolean search, long remaining, String resource) {
    return retry != null && retry.isAfter(now) && belowReserve(search, remaining, resource);
  }

  private static boolean shouldDeferForCooldown(
      Instant retry, Instant now, SharedGitHubBudget.BudgetState budget) {
    return retry != null
        && retry.isAfter(now)
        && budget.cooldownUntil != null
        && budget.cooldownUntil.isAfter(now);
  }

  private GitHubBudgetGrant grant(
      String node,
      String identity,
      SharedGitHubBudget.Acquisition request,
      long remaining,
      Instant reset,
      long window,
      Instant now,
      boolean windowRolled,
      long ceiling) {
    long cost = chargeUnits(request.resource());
    maps.deleteExpired(identity, now);
    Instant until = now.plus(settings.permitLease());
    SharedGitHubBudget.BudgetState budget =
        maps.budgets.get(new SharedGitHubBudget.BudgetKey(identity, request.resource()));
    budget.remaining = Math.max(0, remaining - cost);
    budget.resetAt = reset;
    budget.nextRequestAt = now.plusMillis((window * 1000 + ceiling - 1) / ceiling);
    if (windowRolled) {
      budget.observedResetAt = null;
    }
    SharedGitHubBudget.PermitState permit =
        new SharedGitHubBudget.PermitState(
            request.requestId(),
            identity,
            node,
            request.attemptId(),
            request.resource(),
            until,
            budget.banGeneration);
    maps.permits.put(request.requestId(), permit);
    return new GitHubBudgetGrant(request.requestId(), until, null);
  }

  private Instant nextRetry(
      String identity,
      SharedGitHubBudget.BudgetState budget,
      boolean search,
      long remaining,
      Instant reset,
      Instant now,
      String resource) {
    Instant retry = LocalGitHubBudgetMaps.later(budget.nextRequestAt, budget.cooldownUntil);
    retry = LocalGitHubBudgetMaps.later(retry, leaseRecheck(identity, now));
    if (search) {
      retry = LocalGitHubBudgetMaps.later(retry, traffic.sharedSearchCooldown());
    }
    if (belowReserve(search, remaining, resource) && reset.isAfter(retry == null ? now : retry)) {
      return reset;
    }
    return retry == null ? now : retry;
  }

  private Instant leaseRecheck(String identity, Instant now) {
    Instant latest = null;
    for (SharedGitHubBudget.PermitState permit : maps.permits.values()) {
      if (identity.equals(permit.identity)
          && permit.sendStartedAt == null
          && permit.leasedUntil.isAfter(now)
          && (latest == null || permit.leasedUntil.isAfter(latest))) {
        latest = permit.leasedUntil;
      }
    }
    return latest == null ? null : now.plusSeconds(1);
  }

  private boolean belowReserve(boolean search, long remaining, String resource) {
    long reserve = search ? settings.searchReserve() : settings.coreReserve();
    return remaining <= reserve || remaining < chargeUnits(resource);
  }

  private long ceiling(String identity, String resource) {
    if ("search".equals(resource)) {
      return settings.searchPerMinute();
    }
    if (identity != null && identity.startsWith("github:anonymous:")) {
      return settings.anonymousHourly();
    }
    if ("graphql".equals(resource)) {
      return settings.graphqlHourly();
    }
    return settings.coreHourly();
  }

  private long chargeUnits(String resource) {
    return "graphql".equals(resource) ? settings.graphqlPointCost() : 1L;
  }
}
