package com.kholodilin.collector.integration.github;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Shared concurrent maps for the in-process GitHub budget ledger. */
final class LocalGitHubBudgetMaps {
  final ConcurrentHashMap<SharedGitHubBudget.BudgetKey, SharedGitHubBudget.BudgetState> budgets =
      new ConcurrentHashMap<>();
  final ConcurrentHashMap<UUID, SharedGitHubBudget.PermitState> permits = new ConcurrentHashMap<>();
  final Set<UUID> receipts = ConcurrentHashMap.newKeySet();
  final ConcurrentHashMap<String, Object> identityLocks = new ConcurrentHashMap<>();

  Object lockFor(String identity) {
    return identityLocks.computeIfAbsent(identity, key -> new Object());
  }

  Instant identityWideCooldown(String identity) {
    Instant latest = null;
    for (Map.Entry<SharedGitHubBudget.BudgetKey, SharedGitHubBudget.BudgetState> entry :
        budgets.entrySet()) {
      if (!identity.equals(entry.getKey().identity())) {
        continue;
      }
      Instant cool = entry.getValue().cooldownUntil;
      if (cool != null && (latest == null || cool.isAfter(latest))) {
        latest = cool;
      }
    }
    return latest;
  }

  long maxBan(String identity) {
    long max = 0L;
    for (Map.Entry<SharedGitHubBudget.BudgetKey, SharedGitHubBudget.BudgetState> entry :
        budgets.entrySet()) {
      if (identity.equals(entry.getKey().identity())) {
        max = Math.max(max, entry.getValue().banGeneration);
      }
    }
    return max;
  }

  void deleteExpired(String identity, Instant now) {
    permits
        .entrySet()
        .removeIf(e ->
            identity.equals(e.getValue().identity)
                && e.getValue().leasedUntil.isBefore(now)
                && e.getValue().sendStartedAt == null);
  }

  static Instant later(Instant current, Instant candidate) {
    if (candidate != null && (current == null || candidate.isAfter(current))) {
      return candidate;
    }
    return current;
  }
}
