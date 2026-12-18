package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RequiredArgsConstructor
@RestController
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
@RequestMapping("/internal/v1/github-budget")
public class GitHubBudgetController {
  private final SharedGitHubBudget budget;

  @PostMapping("/acquire")
  public SharedGitHubBudget.Grant acquire(
      @RequestBody SharedGitHubBudget.Acquisition request, Authentication auth) {
    return budget.acquire(auth.getName(), request);
  }

  @PostMapping("/report")
  public ResponseEntity<Void> report(
      @RequestBody SharedGitHubBudget.Report report, Authentication auth) {
    return budget.report(auth.getName(), report)
        ? ResponseEntity.noContent().build()
        : ResponseEntity.notFound().build();
  }

  @PostMapping("/begin-send")
  public ResponseEntity<?> beginSend(@RequestBody BeginSend body, Authentication auth) {
    SharedGitHubBudget.BeginDecision decision =
        budget.beginSendDecision(auth.getName(), body.permitId());
    if (decision.allowed()) {
      return ResponseEntity.noContent().build();
    }
    return ResponseEntity.status(409).body(new Denied(decision.retryAt()));
  }

  public record BeginSend(java.util.UUID permitId) {}

  public record Denied(java.time.Instant retryAt) {}
}
