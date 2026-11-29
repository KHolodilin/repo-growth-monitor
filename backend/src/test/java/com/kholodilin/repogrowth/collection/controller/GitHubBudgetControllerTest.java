package com.kholodilin.repogrowth.collection.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

class GitHubBudgetControllerTest {

  @Test
  void acquireAndReportDelegateToBudget() {
    SharedGitHubBudget budget = mock(SharedGitHubBudget.class);
    GitHubBudgetController controller = new GitHubBudgetController(budget);
    var auth = new UsernamePasswordAuthenticationToken("node-a", null);
    var request =
        new SharedGitHubBudget.Acquisition(
            UUID.randomUUID(),
            new CredentialRequest(2, UUID.randomUUID(), UUID.randomUUID()),
            "repo");
    var grant =
        new SharedGitHubBudget.Grant(
            UUID.randomUUID(), Instant.parse("2026-01-01T00:01:00Z"), null);
    when(budget.acquire("node-a", request)).thenReturn(grant);
    assertThat(controller.acquire(request, auth)).isEqualTo(grant);

    var report =
        new SharedGitHubBudget.Report(
            UUID.randomUUID(), 200, 10L, Instant.parse("2026-01-01T00:00:30Z"), null);
    when(budget.report("node-a", report)).thenReturn(true, false);
    assertThat(controller.report(report, auth).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(controller.report(report, auth).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
  }
}
