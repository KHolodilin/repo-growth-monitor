package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.collection.model.BudgetRow;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.collection.util.GitHubBudgetCooldownPolicy;
import com.kholodilin.repogrowth.collection.util.QuotaIdentityPolicy;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Central, durable quota authority. A node restart never replenishes the shared budget. */
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class SharedGitHubBudget {
  /**
   * @param quotaIdentity optional verified public/anonymous principal override (TZ §5 / §6.1). When
   *     null, identity comes from the vault for the assignment credential.
   */
  public record Acquisition(
      UUID requestId, CredentialRequest assignment, String resource, String quotaIdentity) {
    public Acquisition(UUID requestId, CredentialRequest assignment, String resource) {
      this(requestId, assignment, resource, null);
    }
  }

  public record Grant(UUID permitId, Instant leasedUntil, Instant retryAt) {}

  /**
   * Permit consumption report. {@code status} remains on the wire contract for collectors; {@link
   * GitHubBudgetCooldownPolicy} derives any status-based cooldown when {@link #report} runs.
   */
  public record Report(
      UUID permitId, int status, Long remaining, Instant resetAt, Instant retryAt) {}

  private final GitHubBudgetJdbcRepository budgets;
  private final TransactionTemplate tx;
  private final CredentialVault vault;
  private final GitHubBudgetSettings settings;
  private final Clock clock;

  @Autowired(required = false)
  private io.micrometer.core.instrument.MeterRegistry metrics;

  private void decision(String resource, String decision) {
    if (metrics != null)
      metrics
          .counter("rgm.github.budget.decisions", "resource", resource, "decision", decision)
          .increment();
  }

  public Grant acquire(String node, Acquisition request) {
    if (request.requestId() == null
        || !Set.of("core", "search", "graphql").contains(request.resource()))
      throw new IllegalArgumentException("Invalid quota request");
    return tx.execute(status -> {
      String identity = resolveIdentity(node, request);
      if (!QuotaIdentityPolicy.allowsIndependentBudget(identity)) {
        decision(request.resource(), "denied_unclassified");
        throw new IllegalStateException(
            "Unclassified GitHub quota identity cannot mint an independent budget");
      }
      budgets.advisoryLock(identity);
      return grantOrWait(node, identity, request);
    });
  }

  private String resolveIdentity(String node, Acquisition request) {
    String override = request.quotaIdentity();
    if (override == null || override.isBlank()) {
      return vault.resolve(node, request.assignment()).quotaIdentity();
    }
    // Never trust an arbitrary collector-supplied identity — allowlist only (TZ §6.1).
    if (!settings.allowsPublicIdentity(override)) {
      decision(request.resource(), "denied_public_identity");
      throw new IllegalArgumentException("Public/anonymous quota identity is not allowlisted");
    }
    if (!QuotaIdentityPolicy.allowsIndependentBudget(override)) {
      decision(request.resource(), "denied_unclassified");
      throw new IllegalStateException(
          "Unclassified GitHub quota identity cannot mint an independent budget");
    }
    // Still resolve the assignment so revoked bindings cannot mint public permits.
    vault.resolve(node, request.assignment());
    return override;
  }

  private Grant grantOrWait(String node, String identity, Acquisition request) {
    Instant now = budgets.clockTimestamp();
    Grant replay = replay(node, identity, request, now);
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
    Instant retry = nextRetry(identity, budget, search, remaining, reset);
    if (retry.isAfter(now)) {
      decision(request.resource(), "wait");
      return new Grant(null, null, retry);
    }
    return grant(node, identity, request, remaining, reset, window, now);
  }

  private Grant replay(String node, String identity, Acquisition request, Instant now) {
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

  private Instant nextRetry(
      String identity, BudgetRow budget, boolean search, long remaining, Instant reset) {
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

  private Grant grant(
      String node,
      String identity,
      Acquisition request,
      long remaining,
      Instant reset,
      long window,
      Instant now) {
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
    decision(request.resource(), "grant");
    return new Grant(request.requestId(), until, null);
  }

  public boolean report(String node, Report report) {
    return Boolean.TRUE.equals(
        tx.execute(status -> {
          var identities = budgets.permitIdentities(report.permitId(), node);
          if (identities.isEmpty()) return false;
          budgets.advisoryLock(identities.getFirst());
          var row = budgets.lockPermit(report.permitId(), node);
          if (row.isEmpty()) return false;
          String identity = row.get().identityKey(), resource = row.get().resource();
          // First reporter wins the receipt; conflict means a peer already applied mutations.
          if (!budgets.insertReceipt(report.permitId())) {
            budgets.deletePermit(report.permitId());
            return true;
          }
          // Out-of-order responses may only lower remaining or extend protective waits.
          if (report.remaining() != null && report.remaining() >= 0)
            budgets.lowerRemaining(report.remaining(), identity, resource);
          if (report.resetAt() != null) budgets.extendResetAt(report.resetAt(), identity, resource);
          applyReportedCooldown(
              GitHubBudgetCooldownPolicy.cooldownFor(
                  report.status(), report.resetAt(), report.retryAt(), clock),
              identity,
              resource);
          budgets.deletePermit(report.permitId());
          return true;
        }));
  }

  /**
   * A search 403/429 is that resource's quota window (E01 / IT16). Core and GraphQL keep moving.
   * Subject-wide bans stay on core and GraphQL reports.
   */
  private void applyReportedCooldown(Instant cooldown, String identity, String resource) {
    if (cooldown == null) return;
    if ("search".equals(resource)) budgets.extendResourceCooldown(cooldown, identity, resource);
    else budgets.extendCooldown(cooldown, identity);
  }

  /**
   * B2 / TZ §6.2 — register transport start under the shared ban generation. A grant held after a
   * newer ban does not authorize HTTP.
   */
  public boolean beginSend(String node, UUID permitId) {
    return Boolean.TRUE.equals(
        tx.execute(status -> {
          var identities = budgets.permitIdentities(permitId, node);
          if (identities.isEmpty()) {
            decision("unknown", "begin_send_denied");
            return false;
          }
          budgets.advisoryLock(identities.getFirst());
          Instant now = budgets.clockTimestamp();
          int updated = budgets.beginSend(permitId, node, now);
          decision("unknown", updated == 1 ? "begin_send" : "begin_send_denied");
          return updated == 1;
        }));
  }
}
