package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubBudgetSettings;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SharedGitHubBudgetTest {
  private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

  private SharedGitHubBudget budget() {
    return budget(
        new GitHubBudgetSettings(3000, 20, 10, 1, Duration.ofSeconds(60), List.of(), 5000, 60, 1));
  }

  private SharedGitHubBudget budget(GitHubBudgetSettings settings) {
    return new SharedGitHubBudget(settings, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void acquireGrantsUsableLeaseForClassifiedIdentity() {
    SharedGitHubBudget budget = budget();
    UUID requestId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    GitHubBudgetGrant grant =
        budget.acquire(
            "rgm",
            new SharedGitHubBudget.Acquisition(requestId, attemptId, "core", "github:user:1"));
    assertThat(grant.permitId()).isEqualTo(requestId);
    assertThat(grant.leasedUntil()).isEqualTo(NOW.plusSeconds(60));
    assertThat(grant.retryAt()).isNull();
    assertThat(budget.beginSendDecision("rgm", requestId).allowed()).isTrue();
    assertThat(
            budget.report(
                "rgm",
                new SharedGitHubBudget.Report(requestId, 200, 100L, NOW.plusSeconds(3600), null)))
        .isTrue();
  }

  @Test
  void unclassifiedIdentityIsDenied() {
    SharedGitHubBudget budget = budget();
    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            budget.acquire(
                "rgm",
                new SharedGitHubBudget.Acquisition(
                    UUID.randomUUID(), UUID.randomUUID(), "core", "github:unclassified")))
        .isInstanceOf(com.kholodilin.collector.model.CredentialUnavailableException.class);
  }

  @Test
  void replayReturnsExistingPermit() {
    SharedGitHubBudget budget = budget();
    UUID requestId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    SharedGitHubBudget.Acquisition acquisition =
        new SharedGitHubBudget.Acquisition(requestId, attemptId, "core", "github:user:1");
    GitHubBudgetGrant first = budget.acquire("rgm", acquisition);
    GitHubBudgetGrant replay = budget.acquire("rgm", acquisition);
    assertThat(replay.permitId()).isEqualTo(first.permitId());
    assertThat(replay.leasedUntil()).isEqualTo(first.leasedUntil());
  }

  @Test
  void searchGraphqlAnonymousAndSharedClassificationIdentitiesAcquire() {
    SharedGitHubBudget budget = budget();
    assertThat(
            budget.acquire(
                "rgm",
                new SharedGitHubBudget.Acquisition(
                    UUID.randomUUID(), UUID.randomUUID(), "search", "github:user:1")))
        .extracting(GitHubBudgetGrant::permitId)
        .isNotNull();
    assertThat(
            budget.acquire(
                "rgm",
                new SharedGitHubBudget.Acquisition(
                    UUID.randomUUID(), UUID.randomUUID(), "graphql", "github:user:1")))
        .extracting(GitHubBudgetGrant::permitId)
        .isNotNull();
    assertThat(
            budget.acquire(
                "rgm",
                new SharedGitHubBudget.Acquisition(
                    UUID.randomUUID(), UUID.randomUUID(), "core", "github:anonymous:egress-a")))
        .extracting(GitHubBudgetGrant::permitId)
        .isNotNull();
    assertThat(
            budget.acquire(
                "rgm",
                new SharedGitHubBudget.Acquisition(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "core",
                    QuotaIdentityPolicy.SHARED_CLASSIFICATION)))
        .extracting(GitHubBudgetGrant::permitId)
        .isNotNull();
  }

  @Test
  void allowlistedPublicIdentityAcquires() {
    GitHubBudgetSettings settings =
        new GitHubBudgetSettings(
            3000, 20, 10, 1, Duration.ofSeconds(60), List.of("github:public:bot"), 5000, 60, 1);
    SharedGitHubBudget budget = budget(settings);
    assertThat(
            budget
                .acquire(
                    "rgm",
                    new SharedGitHubBudget.Acquisition(
                        UUID.randomUUID(), UUID.randomUUID(), "core", "github:public:bot"))
                .permitId())
        .isNotNull();
  }

  @Test
  void reportConsumesPermitAndDuplicateOrForeignNodeIsRejected() {
    SharedGitHubBudget budget = budget();
    UUID requestId = UUID.randomUUID();
    budget.acquire(
        "rgm",
        new SharedGitHubBudget.Acquisition(requestId, UUID.randomUUID(), "core", "github:user:1"));
    var report = new SharedGitHubBudget.Report(requestId, 200, 50L, NOW.plusSeconds(3600), null);
    assertThat(budget.report("rgm", report)).isTrue();
    assertThat(budget.report("rgm", report)).isFalse();
    assertThat(budget.report("other", report)).isFalse();
    assertThat(budget.beginSendDecision("rgm", requestId).allowed()).isFalse();
  }

  @Test
  void concurrentDuplicateReportIsIdempotentForAtLeastOneCaller() throws Exception {
    SharedGitHubBudget budget = budget();
    UUID requestId = UUID.randomUUID();
    budget.acquire(
        "rgm",
        new SharedGitHubBudget.Acquisition(requestId, UUID.randomUUID(), "core", "github:user:1"));
    var report = new SharedGitHubBudget.Report(requestId, 200, 50L, NOW.plusSeconds(3600), null);
    var gate = new java.util.concurrent.CyclicBarrier(2);
    var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var first =
          pool.submit(() -> {
            gate.await();
            return budget.report("rgm", report);
          });
      var second =
          pool.submit(() -> {
            gate.await();
            return budget.report("rgm", report);
          });
      boolean a = first.get(5, java.util.concurrent.TimeUnit.SECONDS);
      boolean b = second.get(5, java.util.concurrent.TimeUnit.SECONDS);
      assertThat(a || b).isTrue();
    } finally {
      pool.shutdownNow();
    }
    assertThat(budget.beginSendDecision("rgm", requestId).allowed()).isFalse();
  }

  @Test
  void primaryAndSecondaryCooldownsDeferLaterAcquire() {
    SharedGitHubBudget budget = budget();
    UUID first = UUID.randomUUID();
    budget.acquire(
        "rgm",
        new SharedGitHubBudget.Acquisition(first, UUID.randomUUID(), "search", "github:user:1"));
    budget.report(
        "rgm",
        new SharedGitHubBudget.Report(first, 429, null, NOW.plusSeconds(120), NOW.plusSeconds(90)));
    budget.beginSendDecision("rgm", first);

    GitHubBudgetGrant deferred =
        budget.acquire(
            "rgm",
            new SharedGitHubBudget.Acquisition(
                UUID.randomUUID(), UUID.randomUUID(), "search", "github:user:1"));
    assertThat(deferred.permitId()).isNull();
    assertThat(deferred.retryAt()).isAfter(NOW);

    UUID core = UUID.randomUUID();
    budget.acquire(
        "rgm",
        new SharedGitHubBudget.Acquisition(core, UUID.randomUUID(), "core", "github:user:1"));
    budget.report("rgm", new SharedGitHubBudget.Report(core, 403, 15L, null, NOW.plusSeconds(45)));
    budget.beginSendDecision("rgm", core);

    GitHubBudgetGrant secondaryDeferred =
        budget.acquire(
            "rgm",
            new SharedGitHubBudget.Acquisition(
                UUID.randomUUID(), UUID.randomUUID(), "core", "github:user:1"));
    assertThat(secondaryDeferred.permitId()).isNull();
    assertThat(secondaryDeferred.retryAt()).isAfter(NOW);
  }

  @Test
  void beginSendDeniedAfterIdentityBanBump() {
    SharedGitHubBudget budget = budget();
    UUID requestId = UUID.randomUUID();
    budget.acquire(
        "rgm",
        new SharedGitHubBudget.Acquisition(requestId, UUID.randomUUID(), "core", "github:user:9"));

    UUID other = UUID.randomUUID();
    budget.acquire(
        "rgm",
        new SharedGitHubBudget.Acquisition(other, UUID.randomUUID(), "core", "github:user:9"));
    budget.report("rgm", new SharedGitHubBudget.Report(other, 403, 8L, null, NOW.plusSeconds(30)));
    budget.beginSendDecision("rgm", other);

    SharedGitHubBudget.BeginDecision decision = budget.beginSendDecision("rgm", requestId);
    assertThat(decision.allowed()).isFalse();
    assertThat(decision.retryAt()).isAfter(NOW);
  }

  @Test
  void belowReserveReturnsRetryWithoutGrant() {
    GitHubBudgetSettings tight =
        new GitHubBudgetSettings(100, 20, 10, 1, Duration.ofSeconds(60), List.of(), 5000, 60, 1);
    SharedGitHubBudget budget = budget(tight);
    UUID requestId = UUID.randomUUID();
    budget.acquire(
        "rgm",
        new SharedGitHubBudget.Acquisition(requestId, UUID.randomUUID(), "core", "github:user:1"));
    budget.report(
        "rgm", new SharedGitHubBudget.Report(requestId, 200, 5L, NOW.plusSeconds(3600), null));
    budget.beginSendDecision("rgm", requestId);

    GitHubBudgetGrant retry =
        budget.acquire(
            "rgm",
            new SharedGitHubBudget.Acquisition(
                UUID.randomUUID(), UUID.randomUUID(), "core", "github:user:1"));
    assertThat(retry.permitId()).isNull();
    assertThat(retry.retryAt()).isAfter(NOW);
  }
}
