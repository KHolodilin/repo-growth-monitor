package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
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

/** U15 / U16 — acquire/report idempotency, late reports, and GraphQL remaining adjustment. */
class SharedGitHubBudgetReportTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final UUID ATTEMPT = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

  GitHubBudgetJdbcRepository budgets;
  SharedGitHubBudget service;

  @BeforeEach
  void setUp() {
    budgets = mock(GitHubBudgetJdbcRepository.class);
    CredentialVault vault = mock(CredentialVault.class);
    when(vault.resolve(eq("node-a"), any()))
        .thenReturn(
            new CredentialLease(
                CollectorProtocol.VERSION, "c", "r", "1", "t", NOW, NOW, "github:main"));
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
            new GitHubBudgetSettings(100, 10, 5, 2, Duration.ofSeconds(30)),
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(budgets.clockTimestamp()).thenReturn(NOW);
    when(budgets.insertReceipt(any())).thenReturn(true);
  }

  @Test
  void duplicateReportDoesNotDoubleChargeAfterPermitDeleted() {
    UUID permit = UUID.randomUUID();
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:main"));
    when(budgets.lockPermit(permit, "node-a"))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    permit, "github:main", "node-a", ATTEMPT, "core", NOW.plusSeconds(30))));

    assertThat(service.report("node-a", new Report(permit, 200, 40L, NOW.plusSeconds(3600), null)))
        .isTrue();
    verify(budgets).lowerRemaining(40L, "github:main", "core");
    verify(budgets).insertReceipt(permit);
    verify(budgets).deletePermit(permit);

    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of());
    assertThat(service.report("node-a", new Report(permit, 200, 99L, null, null))).isFalse();
    verify(budgets, times(1)).lowerRemaining(anyLong(), anyString(), anyString());
  }

  @Test
  void unknownSendOutcomeDoesNotFabricateRefund() {
    UUID permit = UUID.randomUUID();
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of());
    assertThat(service.report("node-a", new Report(permit, 0, 5000L, null, null))).isFalse();
    verify(budgets, never()).lowerRemaining(anyLong(), anyString(), anyString());
    verify(budgets, never()).extendCooldown(any(), anyString());
  }

  @Test
  void lateReportOnlyExtendsCooldownNeverShortensBan() {
    UUID permit = UUID.randomUUID();
    Instant staleRetry = NOW.plusSeconds(30);
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:main"));
    when(budgets.lockPermit(permit, "node-a"))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    permit, "github:main", "node-a", ATTEMPT, "graphql", NOW.plusSeconds(30))));

    assertThat(
            service.report(
                "node-a", new Report(permit, 403, 0L, NOW.plusSeconds(3600), staleRetry)))
        .isTrue();
    // Cooldown uses greatest() in SQL — a stale retry cannot pull an existing ban backward.
    verify(budgets).extendResourceCooldown(any(), eq("github:main"), eq("graphql"));
    verify(budgets, never()).extendCooldown(any(), anyString());
    verify(budgets).extendResetAt(NOW.plusSeconds(3600), "github:main", "graphql");
  }

  @Test
  void searchPrimaryLimitStaysOnTheSearchRow() {
    UUID permit = UUID.randomUUID();
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:main"));
    when(budgets.lockPermit(permit, "node-a"))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    permit, "github:main", "node-a", ATTEMPT, "search", NOW.plusSeconds(30))));

    assertThat(service.report("node-a", new Report(permit, 429, 0L, NOW.plusSeconds(60), null)))
        .isTrue();
    verify(budgets).extendResourceCooldown(any(), eq("github:main"), eq("search"));
    verify(budgets)
        .extendResourceCooldown(any(), eq(SharedGitHubBudget.SHARED_SEARCH), eq("search"));
    verify(budgets, never()).extendCooldown(any(), anyString());
  }

  @Test
  void confirmedSecondaryBanCoversTheWholeIdentity() {
    UUID permit = UUID.randomUUID();
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:main"));
    when(budgets.lockPermit(permit, "node-a"))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    permit, "github:main", "node-a", ATTEMPT, "search", NOW.plusSeconds(30))));

    assertThat(service.report("node-a", new Report(permit, 403, null, null, NOW.plusSeconds(45))))
        .isTrue();
    verify(budgets).extendCooldown(NOW.plusSeconds(45), "github:main");
    verify(budgets, never()).extendResourceCooldown(any(), anyString(), anyString());
  }

  @Test
  void permission403WithRemainingQuotaDoesNotPauseNeighbors() {
    UUID permit = UUID.randomUUID();
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:main"));
    when(budgets.lockPermit(permit, "node-a"))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    permit, "github:main", "node-a", ATTEMPT, "core", NOW.plusSeconds(30))));

    assertThat(
            service.report("node-a", new Report(permit, 403, 40L, NOW.plusSeconds(47 * 60), null)))
        .isTrue();
    verify(budgets, never()).extendCooldown(any(), anyString());
    verify(budgets, never()).extendResourceCooldown(any(), anyString(), anyString());
  }

  @Test
  void graphqlPointCostsAreChargedOnceOnTheSharedRow() {
    for (long cost : List.of(20L, 25L, 28L)) {
      UUID permit = UUID.randomUUID();
      when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:main"));
      when(budgets.lockPermit(permit, "node-a"))
          .thenReturn(
              Optional.of(
                  new PermitRow(
                      permit, "github:main", "node-a", ATTEMPT, "graphql", NOW.plusSeconds(30))));
      assertThat(service.report("node-a", new Report(permit, 200, null, null, null, cost)))
          .isTrue();
      verify(budgets).chargeExtra(cost - 1, "github:main", "graphql");
    }
  }

  @Test
  void graphqlActualRemainingAdjustsSharedBudgetMonotonically() {
    UUID permit = UUID.randomUUID();
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:main"));
    when(budgets.lockPermit(permit, "node-a"))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    permit, "github:main", "node-a", ATTEMPT, "graphql", NOW.plusSeconds(30))));

    assertThat(service.report("node-a", new Report(permit, 200, 12L, NOW.plusSeconds(100), null)))
        .isTrue();
    verify(budgets).lowerRemaining(12L, "github:main", "graphql");
  }

  @Test
  void replayAcquireRejectsParameterChangeWithoutSecondPermit() {
    UUID request = UUID.randomUUID();
    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    request, "github:main", "node-a", ATTEMPT, "core", NOW.plusSeconds(60))));

    var grant =
        service.acquire(
            "node-a",
            new Acquisition(
                request,
                new CredentialRequest(CollectorProtocol.VERSION, UUID.randomUUID(), ATTEMPT),
                "core"));
    assertThat(grant.permitId()).isEqualTo(request);
    verify(budgets, never())
        .insertPermit(any(), anyString(), anyString(), any(), anyString(), any());
  }

  @Test
  void activeReservesSurviveLateZeroRemainingFromPastWindow() {
    UUID permit = UUID.randomUUID();
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:main"));
    when(budgets.lockPermit(permit, "node-a"))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    permit, "github:main", "node-a", ATTEMPT, "core", NOW.plusSeconds(30))));
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(new BudgetRow("github:main", "core", 50, NOW.plusSeconds(3600), null, null));

    assertThat(service.report("node-a", new Report(permit, 200, 0L, NOW.minusSeconds(10), null)))
        .isTrue();
    verify(budgets).lowerRemaining(0L, "github:main", "core");
    verify(budgets).extendResetAt(NOW.minusSeconds(10), "github:main", "core");
  }
}
