package com.kholodilin.repogrowth.collection.util;

import com.kholodilin.repogrowth.collection.model.BudgetRow;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Acquisition;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Grant;
import java.time.Instant;
import java.util.function.BiConsumer;

/** Durable GitHub quota grant decisions inside an open budget transaction. */
public final class GitHubBudgetAcquisition {
  private GitHubBudgetAcquisition() {}

  public static Grant acquire(
      GitHubBudgetJdbcRepository budgets,
      GitHubBudgetSettings settings,
      String node,
      String identity,
      Acquisition request,
      BiConsumer<String, String> decision) {
    Instant now = budgets.clockTimestamp();
    Grant replay = replay(budgets, node, identity, request, now);
    if (replay != null) {
      return replay;
    }
    boolean search = request.resource().equals("search");
    long ceiling = search ? settings.searchPerMinute() : settings.coreHourly();
    long window = search ? 60 : 3600;
    budgets.ensureBudgetRow(identity, request.resource(), ceiling, now.plusSeconds(window), now);
    var budget = budgets.lockBudget(identity, request.resource());
    Instant reset = budget.resetAt();
    long remaining = budget.remaining();
    if (!reset.isAfter(now)) {
      remaining = ceiling;
      reset = now.plusSeconds(window);
    }
    Instant retry = nextRetry(budgets, settings, identity, budget, search, remaining, reset);
    if (retry.isAfter(now)) {
      decision.accept(request.resource(), "wait");
      return new Grant(null, null, retry);
    }
    return grant(
        budgets, settings, node, identity, request, remaining, reset, window, now, decision);
  }

  private static Grant replay(
      GitHubBudgetJdbcRepository budgets,
      String node,
      String identity,
      Acquisition request,
      Instant now) {
    var previous = budgets.findPermit(request.requestId());
    if (previous.isEmpty()) {
      return null;
    }
    var row = previous.get();
    if (!node.equals(row.nodeKey())
        || !request.assignment().attemptId().equals(row.attemptId())
        || !identity.equals(row.identityKey())
        || !request.resource().equals(row.resource()))
      throw new IllegalArgumentException("Permit identity conflict");
    Instant until = row.leasedUntil();
    return new Grant(request.requestId(), until, until.isAfter(now) ? null : until);
  }

  private static Instant nextRetry(
      GitHubBudgetJdbcRepository budgets,
      GitHubBudgetSettings settings,
      String identity,
      BudgetRow budget,
      boolean search,
      long remaining,
      Instant reset) {
    Instant retry = budget.nextRequestAt();
    if (budget.cooldownUntil() != null && budget.cooldownUntil().isAfter(retry)) {
      retry = budget.cooldownUntil();
    }
    var active = budgets.activeLeaseUntil(identity);
    if (active.isPresent() && active.get().isAfter(retry)) {
      retry = active.get();
    }
    long reserve = search ? settings.searchReserve() : settings.coreReserve();
    if (remaining <= reserve && reset.isAfter(retry)) {
      retry = reset;
    }
    return retry;
  }

  private static Grant grant(
      GitHubBudgetJdbcRepository budgets,
      GitHubBudgetSettings settings,
      String node,
      String identity,
      Acquisition request,
      long remaining,
      Instant reset,
      long window,
      Instant now,
      BiConsumer<String, String> decision) {
    long ceiling =
        request.resource().equals("search") ? settings.searchPerMinute() : settings.coreHourly();
    budgets.deleteExpiredPermits(identity, now);
    Instant until = now.plus(settings.permitLease());
    budgets.updateBudgetAfterGrant(
        remaining - 1,
        reset,
        now.plusMillis((window * 1000 + ceiling - 1) / ceiling),
        now,
        identity,
        request.resource());
    budgets.insertPermit(
        request.requestId(),
        identity,
        node,
        request.assignment().attemptId(),
        request.resource(),
        until);
    decision.accept(request.resource(), "grant");
    return new Grant(request.requestId(), until, null);
  }
}
