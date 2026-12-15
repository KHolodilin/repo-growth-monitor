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
  public ResponseEntity<Void> beginSend(@RequestBody BeginSend body, Authentication auth) {
    return budget.beginSend(auth.getName(), body.permitId())
        ? ResponseEntity.noContent().build()
        : ResponseEntity.status(409).build();
  }

  public record BeginSend(java.util.UUID permitId) {}
}
