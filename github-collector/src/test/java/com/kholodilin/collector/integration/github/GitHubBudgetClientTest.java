package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.integration.github.GitHubBudgetClient.BeginSendOutcome;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GitHubBudgetClientTest {
  private static final CredentialSettings SETTINGS =
      new CredentialSettings(
          Duration.ofHours(2),
          100,
          1_000,
          Duration.ofSeconds(5),
          Duration.ofSeconds(1),
          Duration.ofSeconds(1),
          List.of(
              new CredentialSettings.Origin(
                  "rgm",
                  URI.create("http://127.0.0.1:9"),
                  "node-service-secret-0123456789012345")));

  @Test
  void authorityRejectsUnknownOrigin() {
    GitHubBudgetClient client = new GitHubBudgetClient(SETTINGS, mock(SharedGitHubBudget.class));

    assertThatThrownBy(() -> client.authority("other"))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  @Test
  void acquireMapsUnexpectedFailuresToBudgetDenied() {
    SharedGitHubBudget budget = mock(SharedGitHubBudget.class);
    when(budget.acquire(any(), any())).thenThrow(new IllegalStateException("broken"));
    GitHubBudgetClient client = new GitHubBudgetClient(SETTINGS, budget);

    assertThatThrownBy(() ->
            client.acquire("rgm", UUID.randomUUID(), UUID.randomUUID(), "core", "github:user:1"))
        .isInstanceOf(CredentialUnavailableException.class)
        .extracting(e -> ((CredentialUnavailableException) e).code())
        .isEqualTo(CredentialUnavailableException.BUDGET_DENIED);
  }

  @Test
  void beginSendFailureReturnsNotAllowed() {
    SharedGitHubBudget budget = mock(SharedGitHubBudget.class);
    when(budget.beginSendDecision(eq("rgm"), any())).thenThrow(new RuntimeException("fail"));
    GitHubBudgetClient client = new GitHubBudgetClient(SETTINGS, budget);

    BeginSendOutcome outcome = client.beginSend("rgm", UUID.randomUUID());

    assertThat(outcome.allowed()).isFalse();
    assertThat(outcome.retryAt()).isNull();
  }

  @Test
  void reportSwallowsBudgetErrors() {
    SharedGitHubBudget budget = mock(SharedGitHubBudget.class);
    doThrow(new RuntimeException("report failed"))
        .when(budget)
        .report(eq("rgm"), any(SharedGitHubBudget.Report.class));
    GitHubBudgetClient client = new GitHubBudgetClient(SETTINGS, budget);
    UUID permitId = UUID.randomUUID();
    GitHubActivePermit permit =
        new GitHubActivePermit(permitId, () -> {}, (id, active) -> {}, () -> {});
    permit.status = 200;

    assertThatCode(() -> client.report("rgm", permitId, permit)).doesNotThrowAnyException();
  }

  @Test
  void acquirePassesThroughCredentialDenial() {
    SharedGitHubBudget budget = mock(SharedGitHubBudget.class);
    when(budget.acquire(any(), any()))
        .thenThrow(
            new CredentialUnavailableException(CredentialUnavailableException.BUDGET_DENIED));
    GitHubBudgetClient client = new GitHubBudgetClient(SETTINGS, budget);

    assertThatThrownBy(() ->
            client.acquire(
                "rgm", UUID.randomUUID(), UUID.randomUUID(), "core", "github:unclassified"))
        .isInstanceOf(CredentialUnavailableException.class)
        .extracting(e -> ((CredentialUnavailableException) e).code())
        .isEqualTo(CredentialUnavailableException.BUDGET_DENIED);
  }

  @Test
  void happyPathDelegatesToSharedBudget() {
    SharedGitHubBudget budget = mock(SharedGitHubBudget.class);
    UUID requestId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    Instant until = Instant.parse("2026-01-01T00:01:00Z");
    when(budget.acquire(eq("rgm"), any(SharedGitHubBudget.Acquisition.class)))
        .thenReturn(new GitHubBudgetGrant(requestId, until, null));
    when(budget.beginSendDecision("rgm", requestId))
        .thenReturn(new SharedGitHubBudget.BeginDecision(true, null));
    GitHubBudgetClient client = new GitHubBudgetClient(SETTINGS, budget);

    GitHubBudgetGrant grant = client.acquire("rgm", requestId, attemptId, "core", "github:user:9");

    assertThat(grant.permitId()).isEqualTo(requestId);
    assertThat(client.beginSend("rgm", requestId).allowed()).isTrue();
  }
}
