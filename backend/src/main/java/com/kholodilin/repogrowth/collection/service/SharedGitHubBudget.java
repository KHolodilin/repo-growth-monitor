package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.collection.model.BudgetRow;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.model.PermitRow;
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
      UUID permitId, int status, Long remaining, Instant resetAt, Instant retryAt, Long cost) {
    public Report(UUID permitId, int status, Long remaining, Instant resetAt, Instant retryAt) {
      this(permitId, status, remaining, resetAt, retryAt, null);
    }
  }

  /** beginSend result. {@code retryAt} is the next legal send when the grant is void. */
  public record BeginDecision(boolean allowed, Instant retryAt) {}

  /**
   * Primary search exhaustion pauses every identity's search until that reset. Core and GraphQL
   * keep their own rows. One in-flight search is enough for the pause to be recorded before the
   * next search leaves.
   */
  static final String SHARED_SEARCH = "github:shared:search";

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
    // System shared probes (access-check classification) skip the public allowlist but still
    // require a resolvable assignment credential (TZ §6.1).
    if (QuotaIdentityPolicy.isSystemSharedIdentity(override) || SHARED_SEARCH.equals(override)) {
      vault.resolve(node, request.assignment());
      return override;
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
    long ceiling = ceiling(identity, request.resource());
    long window = search ? 60 : 3600;
    budgets.ensureBudgetRow(identity, request.resource(), ceiling, now.plusSeconds(window), now);
    var budget = budgets.lockBudget(identity, request.resource());
    Instant reset = budget.resetAt();
    long remaining = budget.remaining();
    boolean windowRolled = !reset.isAfter(now);
    if (windowRolled) {
      remaining = ceiling;
      reset = now.plusSeconds(window);
    }
    Instant retry = nextRetry(identity, budget, search, remaining, reset, now, request.resource());
    if (retry.isAfter(now)) {
      decision(request.resource(), "wait");
      return new Grant(null, null, retry);
    }
    return grant(node, identity, request, remaining, reset, window, now, windowRolled);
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
      String identity,
      BudgetRow budget,
      boolean search,
      long remaining,
      Instant reset,
      Instant now,
      String resource) {
    Instant retry = later(budget.nextRequestAt(), budget.cooldownUntil());
    // An in-flight permit blocks a second send, but a 100ms response must not pin the caller to
    // the rest of the lease. Re-check after a short interval once the row is released.
    retry = later(retry, leaseRecheck(identity, now));
    if (search) {
      retry = later(retry, sharedSearchCooldown());
    }
    if (belowReserve(search, remaining, resource) && reset.isAfter(retry)) {
      return reset;
    }
    return retry;
  }

  private Instant sharedSearchCooldown() {
    Optional<Instant> shared = budgets.earliestCooldown(SHARED_SEARCH);
    return shared == null ? null : shared.orElse(null);
  }

  private static Instant later(Instant current, Instant candidate) {
    if (candidate != null && candidate.isAfter(current)) {
      return candidate;
    }
    return current;
  }

  private Instant leaseRecheck(String identity, Instant now) {
    var active = budgets.activeLeaseUntil(identity);
    if (active.isPresent() && active.get().isAfter(now)) {
      return now.plusSeconds(1);
    }
    return null;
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

  private Grant grant(
      String node,
      String identity,
      Acquisition request,
      long remaining,
      Instant reset,
      long window,
      Instant now,
      boolean windowRolled) {
    long ceiling = ceiling(identity, request.resource());
    long cost = chargeUnits(request.resource());
    budgets.deleteExpiredPermits(identity, now);
    Instant until = now.plus(settings.permitLease());
    budgets.updateBudgetAfterGrant(
        Math.max(0, remaining - cost),
        reset,
        now.plusMillis((window * 1000 + ceiling - 1) / ceiling),
        now,
        identity,
        request.resource());
    if (windowRolled) {
      budgets.markResetEstimated(identity, request.resource());
    }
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
          if (searchPermit(report.permitId())) {
            budgets.advisoryLock(SHARED_SEARCH);
          }
          budgets.advisoryLock(identities.getFirst());
          var row = budgets.lockPermit(report.permitId(), node);
          if (row.isEmpty()) return false;
          String identity = row.get().identityKey(), resource = row.get().resource();
          // First reporter wins the receipt; conflict means a peer already applied mutations.
          if (!budgets.insertReceipt(report.permitId())) {
            budgets.deletePermit(report.permitId());
            return true;
          }
          // Out-of-order responses may only lower remaining. A reset GitHub has already
          // reported only moves forward. The first future header replaces the local estimate.
          if (report.remaining() != null && report.remaining() >= 0)
            budgets.lowerRemaining(report.remaining(), identity, resource);
          if (report.resetAt() != null) budgets.extendResetAt(report.resetAt(), identity, resource);
          chargeReportedCost(report, identity, resource);
          applyReportedCooldown(report, identity, resource);
          budgets.deletePermit(report.permitId());
          return true;
        }));
  }

  /**
   * Primary exhaustion stays on the reporting resource, including search. A confirmed secondary
   * limit freezes the whole identity, and {@link GitHubBudgetJdbcRepository#ensureBudgetRow} copies
   * that ban onto a bucket created afterwards. Permission 403 and 404 apply no subject cooldown.
   */
  private void applyReportedCooldown(Report report, String identity, String resource) {
    GitHubBudgetCooldownPolicy.LimitScope scope =
        GitHubBudgetCooldownPolicy.scope(report.status(), report.remaining(), report.retryAt());
    Instant cooldown =
        GitHubBudgetCooldownPolicy.cooldownFor(
            report.status(), report.remaining(), report.resetAt(), report.retryAt(), clock);
    if (cooldown == null || scope == GitHubBudgetCooldownPolicy.LimitScope.NONE) {
      return;
    }
    if (scope == GitHubBudgetCooldownPolicy.LimitScope.SECONDARY) {
      budgets.extendCooldown(cooldown, identity);
      return;
    }
    budgets.extendResourceCooldown(cooldown, identity, resource);
    if ("search".equals(resource)) {
      budgets.ensureBudgetRow(SHARED_SEARCH, "search", 0, cooldown, clock.instant());
      budgets.extendResourceCooldown(cooldown, SHARED_SEARCH, "search");
    }
  }

  /** GraphQL point cost is charged once on the shared row, not once per collector process. */
  private void chargeReportedCost(Report report, String identity, String resource) {
    if (report.cost() == null || report.cost() <= 0) {
      return;
    }
    long prepaid = chargeUnits(resource);
    if (report.cost() > prepaid) {
      budgets.chargeExtra(report.cost() - prepaid, identity, resource);
    }
  }

  /**
   * B2 / TZ §6.2 — register transport start under the shared ban generation. A grant held after a
   * newer ban does not authorize HTTP.
   */
  public boolean beginSend(String node, UUID permitId) {
    return beginSendDecision(node, permitId).allowed();
  }

  /**
   * Registers transport start. A refusal carries the shared cooldown, or a one-second re-check when
   * the lease or the resource quota is the only reason to wait.
   */
  public BeginDecision beginSendDecision(String node, UUID permitId) {
    return tx.execute(status -> {
      var identities = budgets.permitIdentities(permitId, node);
      if (identities.isEmpty()) {
        decision("unknown", "begin_send_denied");
        return new BeginDecision(false, clock.instant().plusSeconds(1));
      }
      String identity = identities.getFirst();
      boolean search = searchPermit(permitId);
      if (search) {
        budgets.advisoryLock(SHARED_SEARCH);
      }
      budgets.advisoryLock(identity);
      Instant now = budgets.clockTimestamp();
      int updated = budgets.beginSend(permitId, node, now);
      if (updated == 1) {
        decision("unknown", "begin_send");
        return new BeginDecision(true, null);
      }
      decision("unknown", "begin_send_denied");
      releaseUnsent(permitId, node);
      return new BeginDecision(false, deniedUntil(identity, search, now));
    });
  }

  private boolean searchPermit(UUID permitId) {
    Optional<PermitRow> row = budgets.findPermit(permitId);
    return row != null && row.isPresent() && "search".equals(row.get().resource());
  }

  /** A refused grant must not keep the one permit slot for this identity. */
  private void releaseUnsent(UUID permitId, String node) {
    Optional<PermitRow> row = budgets.lockPermit(permitId, node);
    if (row != null && row.isPresent() && row.get().sendStartedAt() == null) {
      budgets.deletePermit(permitId);
    }
  }

  private Instant deniedUntil(String identity, boolean search, Instant now) {
    Instant until = now.plusSeconds(1);
    until = laterCooldown(budgets.earliestCooldown(identity), until);
    if (search) {
      until = laterCooldown(budgets.earliestCooldown(SHARED_SEARCH), until);
    }
    return until;
  }

  private static Instant laterCooldown(Optional<Instant> candidate, Instant until) {
    if (candidate != null && candidate.isPresent() && candidate.get().isAfter(until)) {
      return candidate.get();
    }
    return until;
  }
}
