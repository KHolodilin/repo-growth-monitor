package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.collection.model.BudgetRow;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.model.PermitRow;
import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Acquisition;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Report;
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

class SharedGitHubBudgetTest {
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
    doAnswer(
            inv -> {
              inv.getArgument(0, java.util.function.Consumer.class)
                  .accept(new SimpleTransactionStatus());
              return null;
            })
        .when(tx)
        .executeWithoutResult(any());
    service =
        new SharedGitHubBudget(
            budgets,
            tx,
            vault,
            new GitHubBudgetSettings(100, 10, 5, 2, Duration.ofSeconds(30)),
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(budgets.clockTimestamp()).thenReturn(NOW);
    when(budgets.insertReceipt(any())).thenReturn(true);
  }

  @Test
  void acquireAndReport() {
    UUID request = UUID.randomUUID();
    UUID attempt = UUID.randomUUID();
    assertThatThrownBy(() ->
            service.acquire(
                "n",
                new Acquisition(
                    null,
                    new CredentialRequest(CollectorProtocol.VERSION, UUID.randomUUID(), attempt),
                    "core")))
        .isInstanceOf(IllegalArgumentException.class);
    when(vault.resolve(eq("n"), any()))
        .thenReturn(
            new CredentialLease(CollectorProtocol.VERSION, "c", "r", "1", "t", NOW, NOW, "id"));
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("id", "core"))
        .thenReturn(
            new BudgetRow("id", "core", 20, NOW.plusSeconds(60), NOW.minusSeconds(1), null));
    when(budgets.activeLeaseUntil("id")).thenReturn(Optional.empty());
    assertThat(
            service
                .acquire(
                    "n",
                    new Acquisition(
                        request,
                        new CredentialRequest(
                            CollectorProtocol.VERSION, UUID.randomUUID(), attempt),
                        "core"))
                .permitId())
        .isEqualTo(request);

    when(budgets.permitIdentities(request, "n")).thenReturn(List.of("id"));
    when(budgets.lockPermit(request, "n"))
        .thenReturn(
            Optional.of(new PermitRow(request, "id", "n", attempt, "core", NOW.plusSeconds(5))));
    assertThat(service.report("n", new Report(request, 200, 1L, NOW.plusSeconds(60), null)))
        .isTrue();
    assertThat(service.report("n", new Report(request, 403, null, null, NOW.plusSeconds(30))))
        .isTrue();
  }

  @Test
  void reportReturnsFalseWhenPermitIsMissing() {
    UUID request = UUID.randomUUID();
    when(budgets.permitIdentities(request, "n")).thenReturn(List.of());
    assertThat(service.report("n", new Report(request, 200, -1L, null, null))).isFalse();
    when(budgets.permitIdentities(request, "n")).thenReturn(List.of("id"));
    when(budgets.lockPermit(request, "n")).thenReturn(Optional.empty());
    assertThat(service.report("n", new Report(request, 200, 1L, null, null))).isFalse();
  }
}
