package com.kholodilin.repogrowth.collection.service;


import com.kholodilin.repogrowth.collection.util.GitHubBudgetCooldownPolicy;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import java.time.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import com.kholodilin.repogrowth.collection.util.GitHubBudgetAcquisition;

/** Central, durable quota authority. A node restart never replenishes the shared budget. */
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class SharedGitHubBudget {
  public record Acquisition(UUID requestId, CredentialRequest assignment, String resource) {}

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

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private io.micrometer.core.instrument.MeterRegistry metrics;

  private void decision(String resource, String decision) {
    if (metrics != null)
      metrics
          .counter("rgm.github.budget.decisions", "resource", resource, "decision", decision)
          .increment();
  }

  public SharedGitHubBudget(
      GitHubBudgetJdbcRepository budgets, TransactionTemplate tx, CredentialVault vault) {
    this(
        budgets,
        tx,
        vault,
        new GitHubBudgetSettings(3000, 20, 10, 1, Duration.ofSeconds(60)),
        Clock.systemUTC());
  }

  @org.springframework.beans.factory.annotation.Autowired
  public SharedGitHubBudget(
      GitHubBudgetJdbcRepository budgets,
      TransactionTemplate tx,
      CredentialVault vault,
      GitHubBudgetSettings settings,
      Clock clock) {
    this.tx = tx;
    this.budgets = budgets;
    this.vault = vault;
    this.settings = settings;
    this.clock = clock;
  }

  public Grant acquire(String node, Acquisition request) {
    if (request.requestId() == null
        || !Set.of("core", "search", "graphql").contains(request.resource()))
      throw new IllegalArgumentException("Invalid quota request");
    return tx.execute(status -> {
      String identity = vault.resolve(node, request.assignment()).quotaIdentity();
      budgets.advisoryLock(identity);
      return GitHubBudgetAcquisition.acquire(
          budgets, settings, node, identity, request, this::decision);
    });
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
          // Out-of-order responses may only lower remaining or extend protective waits.
          if (report.remaining() != null && report.remaining() >= 0)
            budgets.lowerRemaining(report.remaining(), identity, resource);
          if (report.resetAt() != null) budgets.extendResetAt(report.resetAt(), identity, resource);
          Instant cooldown =
              GitHubBudgetCooldownPolicy.cooldownFor(report.status(), report.retryAt(), clock);
          if (cooldown != null) budgets.extendCooldown(cooldown, identity);
          budgets.insertReceipt(report.permitId());
          budgets.deletePermit(report.permitId());
          return true;
        }));
  }
}
