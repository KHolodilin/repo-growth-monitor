package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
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
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/** U14 — beginSend refuses after a newer ban generation. */
class SharedGitHubBudgetBeginSendTest {
  private GitHubBudgetJdbcRepository budgets;
  private SharedGitHubBudget service;
  private final UUID permit = UUID.fromString("11111111-1111-1111-1111-111111111111");

  @BeforeEach
  void setUp() {
    budgets = mock(GitHubBudgetJdbcRepository.class);
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(invocation -> {
          @SuppressWarnings("unchecked")
          TransactionCallback<Object> callback = invocation.getArgument(0);
          return callback.doInTransaction(mock(TransactionStatus.class));
        });
    service =
        new SharedGitHubBudget(
            budgets,
            tx,
            mock(CredentialVault.class),
            new GitHubBudgetSettings(5000, 30, 1, 1, Duration.ofMinutes(1)),
            Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC));
  }

  @Test
  void beginSendGrantedWhenPermitMatchesBanGeneration() {
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:user:1"));
    when(budgets.clockTimestamp()).thenReturn(Instant.parse("2026-06-01T12:00:00Z"));
    when(budgets.beginSend(eq(permit), eq("node-a"), any())).thenReturn(1);
    assertThat(service.beginSend("node-a", permit)).isTrue();
  }

  @Test
  void beginSendDeniedWhenBanMoved() {
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of("github:user:1"));
    when(budgets.clockTimestamp()).thenReturn(Instant.parse("2026-06-01T12:00:00Z"));
    when(budgets.beginSend(eq(permit), eq("node-a"), any())).thenReturn(0);
    when(budgets.earliestCooldown("github:user:1"))
        .thenReturn(Optional.of(Instant.parse("2026-06-01T12:01:30Z")));
    assertThat(service.beginSend("node-a", permit)).isFalse();
    assertThat(service.beginSendDecision("node-a", permit).retryAt())
        .isEqualTo(Instant.parse("2026-06-01T12:01:30Z"));
  }

  @Test
  void beginSendDeniedForUnknownPermit() {
    when(budgets.permitIdentities(permit, "node-a")).thenReturn(List.of());
    assertThat(service.beginSend("node-a", permit)).isFalse();
    verify(budgets, never()).beginSend(any(), any(), any());
  }
}
