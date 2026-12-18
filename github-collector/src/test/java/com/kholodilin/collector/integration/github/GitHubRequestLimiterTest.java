package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubBudgetSettings;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.PacingSettings;
import com.kholodilin.collector.util.GitHubHttp;
import java.net.URI;
import java.time.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class GitHubRequestLimiterTest {
  private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  JobRequest job =
      new JobRequest(
          VERSION,
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          TaskType.STATS,
          new RepositoryTarget("202", "owner", "repo"),
          LocalDate.of(2030, 1, 1),
          1,
          Parameters.repository(),
          "results",
          NOW.plusSeconds(600),
          new AuthorizationScope("ctx", "main"));
  LocalGitHubPacer pacer =
      new LocalGitHubPacer(
          Caffeine.newBuilder().maximumSize(10_000).expireAfterAccess(Duration.ofHours(1)).build(),
          new PacingSettings(
              1,
              Duration.ofMillis(1),
              Duration.ofMillis(1),
              Duration.ofMillis(1),
              10_000L,
              Duration.ofHours(1)));

  private CredentialSettings settings() {
    return new CredentialSettings(
        Duration.ofHours(2),
        100,
        1000,
        Duration.ofSeconds(5),
        Duration.ofSeconds(1),
        Duration.ofSeconds(1),
        List.of(
            new CredentialSettings.Origin(
                "rgm", URI.create("http://127.0.0.1:9"), "node-service-secret-0123456789012345")));
  }

  private ExecutionSettings execution() {
    return new ExecutionSettings(
        URI.create("https://api.github.com"),
        Duration.ofMinutes(1),
        Duration.ofMillis(250),
        Duration.ofSeconds(1),
        5,
        5,
        1024);
  }

  private GitHubBudgetSettings budgetSettings() {
    return new GitHubBudgetSettings(
        3000, 20, 10, 1, Duration.ofSeconds(60), List.of(), 5000, 60, 1);
  }

  private GitHubRequestLimiter limiter() {
    SharedGitHubBudget shared = new SharedGitHubBudget(budgetSettings(), CLOCK);
    GitHubBudgetClient budget = new GitHubBudgetClient(settings(), shared);
    GitHubPermitAcquirer acquirer = new GitHubPermitAcquirer(pacer, budget, execution(), CLOCK);
    return new GitHubRequestLimiter(acquirer, new GitHubRateLimitObserver(CLOCK), budget);
  }

  private <T> T scoped(
      GitHubRequestLimiter limiter,
      String origin,
      String resource,
      Function<GitHubRequestLimiter, T> work) {
    return limiter.withRequest(origin, job, resource, () -> work.apply(limiter));
  }

  @Test
  void unsupportedResourceAndUnknownOriginFailClosed() {
    GitHubRequestLimiter limiter = limiter();
    assertThatThrownBy(() ->
            scoped(
                limiter,
                "rgm",
                "actions",
                gate -> gate.acquire(new GitHubQuotaKey("rgm", "main", "github:user:202"))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            scoped(
                limiter,
                "missing",
                "core",
                gate -> gate.acquire(new GitHubQuotaKey("missing", "main", "github:user:202"))))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  @Test
  void observeRequiresAnActivePermitAndNestedAcquireIsForbidden() {
    GitHubRequestLimiter limiter = limiter();
    assertThatThrownBy(() -> limiter.observe(200, new HttpHeaders()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("scope");

    AtomicInteger closes = new AtomicInteger();
    scoped(
        limiter,
        "rgm",
        "core",
        gate -> {
          assertThatThrownBy(() -> gate.observe(200, new HttpHeaders()))
              .isInstanceOf(IllegalStateException.class)
              .hasMessageContaining("active shared permit");

          CredentialedGitHubRequest.Permit permit =
              gate.acquire(new GitHubQuotaKey("rgm", "main", "github:user:202"));
          assertThatThrownBy(
                  () -> gate.acquire(new GitHubQuotaKey("rgm", "main", "github:user:202")))
              .isInstanceOf(IllegalStateException.class)
              .hasMessageContaining("Nested");
          HttpHeaders headers = new HttpHeaders();
          headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "1");
          gate.observe(200, headers);
          permit.close();
          closes.incrementAndGet();
          permit.close();
          return null;
        });
    assertThat(closes.get()).isEqualTo(1);
  }

  @Test
  void unclassifiedQuotaIdentityIsDeniedByCollectorBudget() {
    GitHubRequestLimiter limiter = limiter();
    assertThatThrownBy(() ->
            scoped(
                limiter,
                "rgm",
                "core",
                gate -> gate.acquire(new GitHubQuotaKey("rgm", "main", "github:unclassified"))))
        .isInstanceOf(CredentialUnavailableException.class)
        .extracting(error -> ((CredentialUnavailableException) error).code())
        .isEqualTo(CredentialUnavailableException.BUDGET_DENIED);
  }
}
