package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Acquisition;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/** U10 / IT13 sibling — unclassified vault identity cannot mint an independent shared budget. */
class SharedGitHubBudgetUnclassifiedTest {

  @Test
  void acquireRejectsUnclassifiedIdentity() {
    Instant now = Instant.parse("2026-06-01T12:00:00Z");
    GitHubBudgetJdbcRepository budgets = mock(GitHubBudgetJdbcRepository.class);
    CredentialVault vault = mock(CredentialVault.class);
    when(vault.resolve(eq("node-a"), any()))
        .thenReturn(
            new CredentialLease(
                CollectorProtocol.VERSION, "c", "r", "1", "t", now, now, "github:unclassified"));
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    SharedGitHubBudget shared =
        new SharedGitHubBudget(
            budgets,
            tx,
            vault,
            new GitHubBudgetSettings(100, 10, 5, 2, Duration.ofSeconds(30)),
            Clock.fixed(now, ZoneOffset.UTC));

    assertThatThrownBy(() ->
            shared.acquire(
                "node-a",
                new Acquisition(
                    UUID.randomUUID(),
                    new CredentialRequest(
                        CollectorProtocol.VERSION, UUID.randomUUID(), UUID.randomUUID()),
                    "core")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unclassified");
  }

  @Test
  void acquireRejectsPerCredentialQuota() {
    Instant now = Instant.parse("2026-06-01T12:00:00Z");
    GitHubBudgetJdbcRepository budgets = mock(GitHubBudgetJdbcRepository.class);
    CredentialVault vault = mock(CredentialVault.class);
    when(vault.resolve(eq("node-a"), any()))
        .thenReturn(
            new CredentialLease(
                CollectorProtocol.VERSION,
                "c",
                "r",
                "1",
                "t",
                now,
                now,
                "github:credential:pat-a"));
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    SharedGitHubBudget shared =
        new SharedGitHubBudget(
            budgets,
            tx,
            vault,
            new GitHubBudgetSettings(100, 10, 5, 2, Duration.ofSeconds(30)),
            Clock.fixed(now, ZoneOffset.UTC));

    assertThatThrownBy(() ->
            shared.acquire(
                "node-a",
                new Acquisition(
                    UUID.randomUUID(),
                    new CredentialRequest(
                        CollectorProtocol.VERSION, UUID.randomUUID(), UUID.randomUUID()),
                    "core")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unclassified");
  }
}
