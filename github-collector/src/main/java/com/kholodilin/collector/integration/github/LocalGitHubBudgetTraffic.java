package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.GitHubBudgetSettings;
import com.kholodilin.collector.util.GitHubBudgetCooldownPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Report / begin-send / cooldown mutations for the in-process GitHub budget ledger. */
final class LocalGitHubBudgetTraffic {
  private final GitHubBudgetSettings settings;
  private final Clock clock;
  private final LocalGitHubBudgetMaps maps;

  LocalGitHubBudgetTraffic(GitHubBudgetSettings settings, Clock clock, LocalGitHubBudgetMaps maps) {
    this.settings = settings;
    this.clock = clock;
    this.maps = maps;
  }

  boolean report(String node, SharedGitHubBudget.Report report) {
    SharedGitHubBudget.PermitState permit = maps.permits.get(report.permitId());
    if (permit == null || !node.equals(permit.node)) {
      return false;
    }
    synchronized (maps.lockFor(permit.identity)) {
      if (!maps.receipts.add(report.permitId())) {
        maps.permits.remove(report.permitId());
        return true;
      }
      SharedGitHubBudget.PermitState locked = maps.permits.get(report.permitId());
      if (locked == null || !node.equals(locked.node)) {
        maps.receipts.remove(report.permitId());
        return false;
      }
      locked.receipt = true;
      applyReport(report, locked);
      maps.permits.remove(report.permitId());
      return true;
    }
  }

  SharedGitHubBudget.BeginDecision beginSendDecision(String node, UUID permitId) {
    SharedGitHubBudget.PermitState permit = maps.permits.get(permitId);
    if (permit == null || !node.equals(permit.node)) {
      return new SharedGitHubBudget.BeginDecision(false, clock.instant().plusSeconds(1));
    }
    synchronized (maps.lockFor(permit.identity)) {
      return beginSendLocked(node, permitId, permit);
    }
  }

  Instant sharedSearchCooldown() {
    SharedGitHubBudget.BudgetState shared =
        maps.budgets.get(
            new SharedGitHubBudget.BudgetKey(SharedGitHubBudget.SHARED_SEARCH, "search"));
    return shared == null ? null : shared.cooldownUntil;
  }

  SharedGitHubBudget.BudgetState ensure(
      String identity, String resource, long ceiling, Instant resetAt, Instant nextAt) {
    SharedGitHubBudget.BudgetKey key = new SharedGitHubBudget.BudgetKey(identity, resource);
    return maps.budgets.computeIfAbsent(
        key,
        ignored -> {
          SharedGitHubBudget.BudgetState state = new SharedGitHubBudget.BudgetState();
          state.remaining = ceiling;
          state.resetAt = resetAt;
          state.nextRequestAt = nextAt;
          Instant banned = maps.identityWideCooldown(identity);
          if (banned != null) {
            state.cooldownUntil = banned;
            state.banGeneration = maps.maxBan(identity);
          }
          return state;
        });
  }

  private SharedGitHubBudget.BeginDecision beginSendLocked(
      String node, UUID permitId, SharedGitHubBudget.PermitState permit) {
    SharedGitHubBudget.PermitState locked = maps.permits.get(permitId);
    if (locked == null || !node.equals(locked.node) || locked.sendStartedAt != null) {
      Instant until = deniedUntil(locked == null ? permit.identity : locked.identity, permit);
      if (locked != null && locked.sendStartedAt == null) {
        maps.permits.remove(permitId);
      }
      return new SharedGitHubBudget.BeginDecision(false, until);
    }
    SharedGitHubBudget.BudgetState budget =
        maps.budgets.get(new SharedGitHubBudget.BudgetKey(locked.identity, locked.resource));
    long ban = budget == null ? 0L : budget.banGeneration;
    if (locked.banGeneration < ban) {
      maps.permits.remove(permitId);
      return new SharedGitHubBudget.BeginDecision(false, deniedUntil(locked.identity, locked));
    }
    locked.sendStartedAt = clock.instant();
    return new SharedGitHubBudget.BeginDecision(true, null);
  }

  private void applyReport(
      SharedGitHubBudget.Report report, SharedGitHubBudget.PermitState locked) {
    SharedGitHubBudget.BudgetState budget =
        maps.budgets.get(new SharedGitHubBudget.BudgetKey(locked.identity, locked.resource));
    if (budget == null) {
      return;
    }
    if (report.remaining() != null && report.remaining() >= 0) {
      budget.remaining = Math.min(budget.remaining, report.remaining());
    }
    if (report.resetAt() != null
        && (budget.observedResetAt == null || report.resetAt().isAfter(budget.observedResetAt))) {
      budget.resetAt = report.resetAt();
      budget.observedResetAt = report.resetAt();
    }
    chargeReportedCost(report, budget, locked.resource);
    applyCooldown(report, locked.identity, locked.resource, budget);
  }

  private void chargeReportedCost(
      SharedGitHubBudget.Report report, SharedGitHubBudget.BudgetState budget, String resource) {
    if (report.cost() == null || report.cost() <= 0) {
      return;
    }
    long prepaid = "graphql".equals(resource) ? settings.graphqlPointCost() : 1L;
    if (report.cost() > prepaid) {
      budget.remaining = Math.max(0, budget.remaining - (report.cost() - prepaid));
    }
  }

  private void applyCooldown(
      SharedGitHubBudget.Report report,
      String identity,
      String resource,
      SharedGitHubBudget.BudgetState budget) {
    GitHubBudgetCooldownPolicy.LimitScope scope =
        GitHubBudgetCooldownPolicy.scope(report.status(), report.remaining(), report.retryAt());
    Instant cooldown =
        GitHubBudgetCooldownPolicy.cooldownFor(
            report.status(), report.remaining(), report.resetAt(), report.retryAt(), clock);
    if (cooldown == null || scope == GitHubBudgetCooldownPolicy.LimitScope.NONE) {
      return;
    }
    if (scope == GitHubBudgetCooldownPolicy.LimitScope.SECONDARY) {
      extendIdentityCooldown(identity, cooldown);
      return;
    }
    budget.cooldownUntil = LocalGitHubBudgetMaps.later(budget.cooldownUntil, cooldown);
    if ("search".equals(resource)) {
      SharedGitHubBudget.BudgetState shared =
          ensure(SharedGitHubBudget.SHARED_SEARCH, "search", 0, cooldown, clock.instant());
      shared.cooldownUntil = LocalGitHubBudgetMaps.later(shared.cooldownUntil, cooldown);
    }
  }

  private void extendIdentityCooldown(String identity, Instant cooldown) {
    long ban = maps.maxBan(identity) + 1;
    for (Map.Entry<SharedGitHubBudget.BudgetKey, SharedGitHubBudget.BudgetState> entry :
        maps.budgets.entrySet()) {
      if (identity.equals(entry.getKey().identity())) {
        SharedGitHubBudget.BudgetState state = entry.getValue();
        state.cooldownUntil = LocalGitHubBudgetMaps.later(state.cooldownUntil, cooldown);
        state.banGeneration = ban;
      }
    }
  }

  private Instant deniedUntil(String identity, SharedGitHubBudget.PermitState permit) {
    Instant until = clock.instant().plusSeconds(1);
    SharedGitHubBudget.BudgetState own =
        maps.budgets.get(new SharedGitHubBudget.BudgetKey(identity, permit.resource));
    if (own != null) {
      until = LocalGitHubBudgetMaps.later(until, own.cooldownUntil);
    }
    if ("search".equals(permit.resource)) {
      until = LocalGitHubBudgetMaps.later(until, sharedSearchCooldown());
    }
    return until;
  }
}
