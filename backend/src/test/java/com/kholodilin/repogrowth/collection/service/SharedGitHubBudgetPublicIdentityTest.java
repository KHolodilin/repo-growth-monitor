package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.collection.model.BudgetRow;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Acquisition;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/** Public/anonymous quotaIdentity override must be allowlisted (TZ §5 / §6.1). */
class SharedGitHubBudgetPublicIdentityTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

  GitHubBudgetJdbcRepository budgets;
  CredentialVault vault;
  SharedGitHubBudget service;

  @BeforeEach
  void setUp() {
    budgets = mock(GitHubBudgetJdbcRepository.class);
    vault = mock(CredentialVault.class);
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, org.springframework.transaction.support.TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    service =
        new SharedGitHubBudget(
            budgets,
            tx,
            vault,
            new GitHubBudgetSettings(
                100, 10, 5, 2, Duration.ofSeconds(30), List.of("github:anonymous:default")),
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(budgets.clockTimestamp()).thenReturn(NOW);
    when(vault.resolve(eq("node-a"), any()))
        .thenReturn(
            new CredentialLease(
                CollectorProtocol.VERSION, "c", "r", "1", "t", NOW, NOW, "github:user:1"));
  }

  @Test
  void allowlistedAnonymousOverrideGrants() {
    UUID request = UUID.randomUUID();
    UUID attempt = UUID.randomUUID();
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:anonymous:default", "core"))
        .thenReturn(
            new BudgetRow(
                "github:anonymous:default",
                "core",
                50,
                NOW.plusSeconds(3600),
                NOW.minusSeconds(1),
                null));
    when(budgets.activeLeaseUntil("github:anonymous:default")).thenReturn(Optional.empty());

    var grant =
        service.acquire(
            "node-a",
            new Acquisition(
                request,
                new CredentialRequest(CollectorProtocol.VERSION, UUID.randomUUID(), attempt),
                "core",
                "github:anonymous:default"));
    assertThat(grant.permitId()).isEqualTo(request);
    verify(budgets)
        .ensureBudgetRow(eq("github:anonymous:default"), eq("core"), eq(60L), any(), eq(NOW));
  }

  @Test
  void unknownPublicIdentityIsRejected() {
    assertThatThrownBy(() ->
            service.acquire(
                "node-a",
                new Acquisition(
                    UUID.randomUUID(),
                    new CredentialRequest(
                        CollectorProtocol.VERSION, UUID.randomUUID(), UUID.randomUUID()),
                    "core",
                    "github:anonymous:other")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("allowlisted");
  }

  @Test
  void systemSharedClassificationOverrideGrantsWithoutAllowlist() {
    UUID request = UUID.randomUUID();
    UUID attempt = UUID.randomUUID();
    String identity =
        com.kholodilin.repogrowth.collection.util.QuotaIdentityPolicy.SHARED_CLASSIFICATION;
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget(identity, "core"))
        .thenReturn(
            new BudgetRow(identity, "core", 50, NOW.plusSeconds(3600), NOW.minusSeconds(1), null));
    when(budgets.activeLeaseUntil(identity)).thenReturn(Optional.empty());

    var grant =
        service.acquire(
            "node-a",
            new Acquisition(
                request,
                new CredentialRequest(CollectorProtocol.VERSION, UUID.randomUUID(), attempt),
                "core",
                identity));
    assertThat(grant.permitId()).isEqualTo(request);
    verify(budgets).ensureBudgetRow(eq(identity), eq("core"), eq(100L), any(), eq(NOW));
  }
}
