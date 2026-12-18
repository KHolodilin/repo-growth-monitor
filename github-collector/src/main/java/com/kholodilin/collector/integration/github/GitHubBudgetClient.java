package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Facade over the collector-owned {@link SharedGitHubBudget}. Budget never round-trips to the
 * backend vault lease API.
 */
@RequiredArgsConstructor
@Slf4j
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public class GitHubBudgetClient {
  private final CredentialSettings settings;
  private final SharedGitHubBudget budget;

  public CredentialSettings.Origin authority(String origin) {
    return settings.origins().stream()
        .filter(o -> o.origin().equals(origin))
        .findFirst()
        .orElseThrow(CredentialUnavailableException::new);
  }

  public GitHubBudgetGrant acquire(
      String origin, UUID requestId, UUID attemptId, String resource, String quotaIdentity) {
    authority(origin);
    try {
      return budget.acquire(
          origin,
          new SharedGitHubBudget.Acquisition(requestId, attemptId, resource, quotaIdentity));
    } catch (CredentialUnavailableException denied) {
      log.warn("GitHub budget acquire denied origin={} reason={}", origin, denied.code());
      throw denied;
    } catch (RuntimeException error) {
      log.warn("GitHub budget acquire denied origin={} reason={}", origin, error.toString());
      throw new CredentialUnavailableException(CredentialUnavailableException.BUDGET_DENIED);
    }
  }

  public void report(String origin, UUID permitId, GitHubActivePermit permit) {
    authority(origin);
    try {
      budget.report(
          origin,
          new SharedGitHubBudget.Report(
              permitId, permit.status, permit.remaining, permit.reset, permit.retry, permit.cost));
    } catch (RuntimeException unavailable) {
      log.warn(
          "GitHub budget report failed origin={} permitId={} status={}",
          origin,
          permitId,
          permit.status,
          unavailable);
    }
  }

  /** beginSend outcome. {@code retryAt} is set when the shared budget refuses the send. */
  public record BeginSendOutcome(boolean allowed, Instant retryAt) {}

  /**
   * Registers transport start under the local ban generation. A refusal carries the budget's retry
   * instant so the caller waits instead of spending a technical attempt.
   */
  public BeginSendOutcome beginSend(String origin, UUID permitId) {
    authority(origin);
    try {
      SharedGitHubBudget.BeginDecision decision = budget.beginSendDecision(origin, permitId);
      return new BeginSendOutcome(decision.allowed(), decision.retryAt());
    } catch (RuntimeException denied) {
      log.warn(
          "GitHub budget begin-send denied origin={} permitId={} reason={}",
          origin,
          permitId,
          denied.toString());
      return new BeginSendOutcome(false, null);
    }
  }
}
