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
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class SharedGitHubBudgetAcquireTest {

  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final UUID ATTEMPT = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

  private GitHubBudgetJdbcRepository budgets;
  private GitHubBudgetSettings settings;
  private SimpleMeterRegistry metrics;
  private SharedGitHubBudget service;

  @BeforeEach
  void setUp() {
    budgets = mock(GitHubBudgetJdbcRepository.class);
    settings = new GitHubBudgetSettings(100, 10, 5, 2, Duration.ofSeconds(30));
    CredentialVault vault = mock(CredentialVault.class);
    when(vault.resolve(eq("node-a"), any()))
        .thenReturn(
            new CredentialLease(
                CollectorProtocol.VERSION, "c", "r", "1", "t", NOW, NOW, "github:main"));
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    metrics = new SimpleMeterRegistry();
    service =
        new SharedGitHubBudget(budgets, tx, vault, settings, Clock.fixed(NOW, ZoneOffset.UTC));
    ReflectionTestUtils.setField(service, "metrics", metrics);
    when(budgets.clockTimestamp()).thenReturn(NOW);
  }

  @Test
  void replaysAnExistingPermitForTheSameRequest() {
    UUID request = UUID.randomUUID();
    Instant leased = NOW.plusSeconds(120);
    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(new PermitRow(request, "github:main", "node-a", ATTEMPT, "core", leased)));

    var grant = service.acquire("node-a", acquisition(request, "core"));

    assertThat(grant.permitId()).isEqualTo(request);
    assertThat(grant.leasedUntil()).isEqualTo(leased);
    assertThat(grant.retryAt()).isNull();
    verify(budgets, never()).lockBudget(anyString(), anyString());
    assertThat(metrics.getMeters()).isEmpty();
  }

  @Test
  void replayRejectsConflictingPermitIdentity() {
    UUID request = UUID.randomUUID();
    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(new PermitRow(request, "github:main", "node-b", ATTEMPT, "core", NOW)));

    assertThatThrownBy(() -> service.acquire("node-a", acquisition(request, "core")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Permit identity conflict");
  }

  @Test
  void deniesUnclassifiedQuotaIdentity() {
    CredentialVault vault = mock(CredentialVault.class);
    when(vault.resolve(eq("node-a"), any()))
        .thenReturn(
            new CredentialLease(
                CollectorProtocol.VERSION, "c", "r", "1", "t", NOW, NOW, "github:unclassified"));
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    SharedGitHubBudget denied =
        new SharedGitHubBudget(budgets, tx, vault, settings, Clock.fixed(NOW, ZoneOffset.UTC));
    assertThatThrownBy(() -> denied.acquire("node-a", acquisition(UUID.randomUUID(), "core")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unclassified");
  }

  @Test
  void grantsCoreQuotaWhenRetryWindowHasPassed() {
    UUID request = UUID.randomUUID();
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(
            new BudgetRow(
                "github:main", "core", 20, NOW.plusSeconds(3600), NOW.minusSeconds(1), null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());

    var grant = service.acquire("node-a", acquisition(request, "core"));

    assertThat(grant.permitId()).isEqualTo(request);
    assertThat(grant.retryAt()).isNull();
    assertThat(decisions("core", "grant")).isEqualTo(1);
    assertThat(decisions("core", "wait")).isZero();
    verify(budgets).ensureBudgetRow(eq("github:main"), eq("core"), eq(100L), any(), eq(NOW));
    verify(budgets)
        .insertPermit(eq(request), eq("github:main"), eq("node-a"), eq(ATTEMPT), eq("core"), any());
  }

  /** U11 — remaining equal to the reserve waits; one unit above the reserve can be granted. */
  @Test
  void reserveBoundaryWaitsAndOneAboveReserveGrants() {
    UUID blocked = UUID.randomUUID();
    when(budgets.findPermit(blocked)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(
            new BudgetRow(
                "github:main", "core", 5, NOW.plusSeconds(3600), NOW.minusSeconds(1), null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());

    var wait = service.acquire("node-a", acquisition(blocked, "core"));
    assertThat(wait.permitId()).isNull();
    assertThat(wait.retryAt()).isEqualTo(NOW.plusSeconds(3600));
    verify(budgets, never())
        .insertPermit(any(), anyString(), anyString(), any(), anyString(), any());

    UUID allowed = UUID.randomUUID();
    when(budgets.findPermit(allowed)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(
            new BudgetRow(
                "github:main", "core", 6, NOW.plusSeconds(3600), NOW.minusSeconds(1), null));

    var grant = service.acquire("node-a", acquisition(allowed, "core"));
    assertThat(grant.permitId()).isEqualTo(allowed);
    verify(budgets)
        .updateBudgetAfterGrant(eq(5L), any(), any(), eq(NOW), eq("github:main"), eq("core"));
    verify(budgets, never()).markResetEstimated(anyString(), anyString());
  }

  /** U12 — a future reset does not add to pacing when remaining is above the reserve. */
  @Test
  void futureResetDoesNotStackOntoPacing() {
    UUID request = UUID.randomUUID();
    Instant pacing = NOW.plusSeconds(10);
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(new BudgetRow("github:main", "core", 40, NOW.plusSeconds(3600), pacing, null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());

    var grant = service.acquire("node-a", acquisition(request, "core"));

    assertThat(grant.permitId()).isNull();
    assertThat(grant.retryAt()).isEqualTo(pacing);
    verify(budgets, never())
        .insertPermit(any(), anyString(), anyString(), any(), anyString(), any());
  }

  @Test
  void waitsWhenTheNextRetryIsStillInTheFuture() {
    UUID request = UUID.randomUUID();
    Instant retry = NOW.plusSeconds(90);
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "search"))
        .thenReturn(new BudgetRow("github:main", "search", 8, NOW.plusSeconds(60), retry, null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());

    var grant = service.acquire("node-a", acquisition(request, "search"));

    assertThat(grant.permitId()).isNull();
    assertThat(grant.retryAt()).isEqualTo(retry);
    assertThat(decisions("search", "wait")).isEqualTo(1);
    assertThat(decisions("search", "grant")).isZero();
    verify(budgets, never())
        .insertPermit(any(), anyString(), anyString(), any(), anyString(), any());
  }

  @Test
  void refreshesCoreRemainingWhenResetWindowExpired() {
    UUID request = UUID.randomUUID();
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(
            new BudgetRow(
                "github:main", "core", 0, NOW.minusSeconds(1), NOW.minusSeconds(5), null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());

    var grant = service.acquire("node-a", acquisition(request, "core"));

    assertThat(grant.permitId()).isEqualTo(request);
    verify(budgets)
        .updateBudgetAfterGrant(eq(99L), any(), any(), eq(NOW), eq("github:main"), eq("core"));
    verify(budgets).markResetEstimated("github:main", "core");
  }

  @Test
  void rejectsUnknownQuotaResourcesAndGraphqlUsesCoreCeiling() {
    assertThatThrownBy(() -> service.acquire("node-a", acquisition(UUID.randomUUID(), "graphql-x")))
        .isInstanceOf(IllegalArgumentException.class);
    UUID request = UUID.randomUUID();
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "graphql"))
        .thenReturn(
            new BudgetRow(
                "github:main", "graphql", 20, NOW.plusSeconds(3600), NOW.minusSeconds(1), null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());
    assertThat(service.acquire("node-a", acquisition(request, "graphql")).permitId())
        .isEqualTo(request);
  }

  @Test
  void replayCoversExpiredLeaseAndRemainingIdentityMismatches() {
    UUID request = UUID.randomUUID();
    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    request, "github:main", "node-a", ATTEMPT, "core", NOW.minusSeconds(5))));
    var expired = service.acquire("node-a", acquisition(request, "core"));
    assertThat(expired.retryAt()).isEqualTo(NOW.minusSeconds(5));

    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(
                new PermitRow(request, "other", "node-a", ATTEMPT, "core", NOW.plusSeconds(5))));
    assertThatThrownBy(() -> service.acquire("node-a", acquisition(request, "core")))
        .isInstanceOf(IllegalArgumentException.class);

    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    request,
                    "github:main",
                    "node-a",
                    UUID.randomUUID(),
                    "core",
                    NOW.plusSeconds(5))));
    assertThatThrownBy(() -> service.acquire("node-a", acquisition(request, "core")))
        .isInstanceOf(IllegalArgumentException.class);

    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(
                new PermitRow(
                    request, "github:main", "node-a", ATTEMPT, "search", NOW.plusSeconds(5))));
    assertThatThrownBy(() -> service.acquire("node-a", acquisition(request, "core")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void waitsOnCooldownActiveLeaseAndReserve() {
    UUID request = UUID.randomUUID();
    Instant cooldown = NOW.plusSeconds(40);
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(
            new BudgetRow(
                "github:main", "core", 20, NOW.plusSeconds(3600), NOW.minusSeconds(1), cooldown));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());
    assertThat(service.acquire("node-a", acquisition(request, "core")).retryAt())
        .isEqualTo(cooldown);

    Instant lease = NOW.plusSeconds(80);
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(
            new BudgetRow(
                "github:main", "core", 20, NOW.plusSeconds(3600), NOW.minusSeconds(1), null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.of(lease));
    assertThat(service.acquire("node-a", acquisition(UUID.randomUUID(), "core")).retryAt())
        .isEqualTo(NOW.plusSeconds(1));

    Instant reset = NOW.plusSeconds(120);
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "core"))
        .thenReturn(new BudgetRow("github:main", "core", 5, reset, NOW.minusSeconds(1), null));
    assertThat(service.acquire("node-a", acquisition(UUID.randomUUID(), "core")).retryAt())
        .isEqualTo(reset);
  }

  @Test
  void graphqlUsesItsOwnCeilingAndPointCost() {
    UUID request = UUID.randomUUID();
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "graphql"))
        .thenReturn(
            new BudgetRow(
                "github:main", "graphql", 4000, NOW.plusSeconds(3600), NOW.minusSeconds(1), null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());

    var grant = service.acquire("node-a", acquisition(request, "graphql"));

    assertThat(grant.permitId()).isEqualTo(request);
    verify(budgets).ensureBudgetRow(eq("github:main"), eq("graphql"), eq(5000L), any(), eq(NOW));
    verify(budgets)
        .updateBudgetAfterGrant(eq(3999L), any(), any(), eq(NOW), eq("github:main"), eq("graphql"));
  }

  private double decisions(String resource, String decision) {
    var counter =
        metrics
            .find("rgm.github.budget.decisions")
            .tag("resource", resource)
            .tag("decision", decision)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  private static Acquisition acquisition(UUID requestId, String resource) {
    return new Acquisition(
        requestId,
        new CredentialRequest(CollectorProtocol.VERSION, UUID.randomUUID(), ATTEMPT),
        resource);
  }
}
