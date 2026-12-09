package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.util.GitHubBudgetAcquisition;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.collection.model.BudgetRow;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.model.PermitRow;
import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Acquisition;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GitHubBudgetAcquisitionTest {

  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final UUID ATTEMPT = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

  private GitHubBudgetJdbcRepository budgets;
  private GitHubBudgetSettings settings;
  private final List<String> decisions = new ArrayList<>();

  @BeforeEach
  void setUp() {
    budgets = mock(GitHubBudgetJdbcRepository.class);
    settings = new GitHubBudgetSettings(100, 10, 5, 2, Duration.ofSeconds(30));
    decisions.clear();
    when(budgets.clockTimestamp()).thenReturn(NOW);
  }

  @Test
  void replaysAnExistingPermitForTheSameRequest() {
    UUID request = UUID.randomUUID();
    Instant leased = NOW.plusSeconds(120);
    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(new PermitRow(request, "github:main", "node-a", ATTEMPT, "core", leased)));

    var grant =
        GitHubBudgetAcquisition.acquire(
            budgets,
            settings,
            "node-a",
            "github:main",
            acquisition(request, "core"),
            this::recordDecision);

    assertThat(grant.permitId()).isEqualTo(request);
    assertThat(grant.leasedUntil()).isEqualTo(leased);
    assertThat(grant.retryAt()).isNull();
    verify(budgets, never()).lockBudget(anyString(), anyString());
    assertThat(decisions).isEmpty();
  }

  @Test
  void replayRejectsConflictingPermitIdentity() {
    UUID request = UUID.randomUUID();
    when(budgets.findPermit(request))
        .thenReturn(
            Optional.of(new PermitRow(request, "github:main", "node-b", ATTEMPT, "core", NOW)));

    assertThatThrownBy(() ->
            GitHubBudgetAcquisition.acquire(
                budgets,
                settings,
                "node-a",
                "github:main",
                acquisition(request, "core"),
                this::recordDecision))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Permit identity conflict");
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

    var grant =
        GitHubBudgetAcquisition.acquire(
            budgets,
            settings,
            "node-a",
            "github:main",
            acquisition(request, "core"),
            this::recordDecision);

    assertThat(grant.permitId()).isEqualTo(request);
    assertThat(grant.retryAt()).isNull();
    assertThat(decisions).containsExactly("core:grant");
    verify(budgets).ensureBudgetRow(eq("github:main"), eq("core"), eq(100L), any(), eq(NOW));
    verify(budgets)
        .insertPermit(eq(request), eq("github:main"), eq("node-a"), eq(ATTEMPT), eq("core"), any());
  }

  @Test
  void waitsWhenTheNextRetryIsStillInTheFuture() {
    UUID request = UUID.randomUUID();
    Instant retry = NOW.plusSeconds(90);
    when(budgets.findPermit(request)).thenReturn(Optional.empty());
    when(budgets.lockBudget("github:main", "search"))
        .thenReturn(new BudgetRow("github:main", "search", 8, NOW.plusSeconds(60), retry, null));
    when(budgets.activeLeaseUntil("github:main")).thenReturn(Optional.empty());

    var grant =
        GitHubBudgetAcquisition.acquire(
            budgets,
            settings,
            "node-a",
            "github:main",
            acquisition(request, "search"),
            this::recordDecision);

    assertThat(grant.permitId()).isNull();
    assertThat(grant.retryAt()).isEqualTo(retry);
    assertThat(decisions).containsExactly("search:wait");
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

    var grant =
        GitHubBudgetAcquisition.acquire(
            budgets,
            settings,
            "node-a",
            "github:main",
            acquisition(request, "core"),
            this::recordDecision);

    assertThat(grant.permitId()).isEqualTo(request);
    verify(budgets)
        .updateBudgetAfterGrant(eq(99L), any(), any(), eq(NOW), eq("github:main"), eq("core"));
  }

  private void recordDecision(String resource, String decision) {
    decisions.add(resource + ":" + decision);
  }

  private static Acquisition acquisition(UUID requestId, String resource) {
    return new Acquisition(
        requestId,
        new CredentialRequest(CollectorProtocol.VERSION, UUID.randomUUID(), ATTEMPT),
        resource);
  }
}
