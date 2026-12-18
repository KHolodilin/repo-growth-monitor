package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubRequestFailureException;
import com.kholodilin.collector.model.PacingSettings;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.net.URI;
import java.time.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GitHubPermitAcquirerTest {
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

  GitHubQuotaKey key = new GitHubQuotaKey("rgm", "main", "github:user:202");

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

  private LocalGitHubPacer pacer() {
    return new LocalGitHubPacer(
        Caffeine.newBuilder().maximumSize(10_000).expireAfterAccess(Duration.ofHours(1)).build(),
        new PacingSettings(
            1,
            Duration.ofMillis(1),
            Duration.ofMillis(1),
            Duration.ofMillis(1),
            10_000L,
            Duration.ofHours(1)));
  }

  private GitHubPermitAcquirer acquirer(LocalGitHubPacer pacer, GitHubBudgetClient budget) {
    return new GitHubPermitAcquirer(pacer, budget, execution(), CLOCK);
  }

  @Test
  void mismatchedQuotaKeyIsUnavailableBeforePacing() {
    GitHubBudgetClient budget = mock(GitHubBudgetClient.class);
    GitHubPermitAcquirer acquirer = acquirer(pacer(), budget);
    assertThatThrownBy(() ->
            acquirer.acquire(
                "rgm", job, "core", new GitHubQuotaKey("other", "main", "github:user:202")))
        .isInstanceOf(CredentialUnavailableException.class);
    assertThatThrownBy(() ->
            acquirer.acquire(
                "rgm", job, "core", new GitHubQuotaKey("rgm", "wrong", "github:user:202")))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  @Test
  void localPacingExhaustionSurfacesAsTooManyRequests() {
    LocalGitHubPacer slow =
        new LocalGitHubPacer(
            Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterAccess(Duration.ofHours(1))
                .build(),
            new PacingSettings(
                1,
                Duration.ofHours(1),
                Duration.ofHours(1),
                Duration.ofHours(1),
                10_000L,
                Duration.ofHours(1)));
    CredentialedGitHubRequest.Permit held =
        slow.tryAcquire("rgm:github:user:202", "core").orElseThrow();
    GitHubBudgetClient budget = mock(GitHubBudgetClient.class);
    GitHubPermitAcquirer blocked = acquirer(slow, budget);
    assertThatThrownBy(() -> blocked.acquire("rgm", job, "core", key))
        .isInstanceOf(GitHubRateLimitedException.class);
    held.close();
  }

  @Test
  void shortOrMissingGrantsCloseTheLocalPermitAndMapToFailures() {
    GitHubBudgetClient nullGrant = mock(GitHubBudgetClient.class);
    when(nullGrant.acquire(anyString(), any(), any(), anyString(), anyString())).thenReturn(null);
    assertThatThrownBy(() -> acquirer(pacer(), nullGrant).acquire("rgm", job, "core", key))
        .isInstanceOf(GitHubRateLimitedException.class);

    GitHubBudgetClient shortGrant = mock(GitHubBudgetClient.class);
    when(shortGrant.acquire(anyString(), any(), any(), anyString(), anyString()))
        .thenReturn(
            new GitHubBudgetGrant(UUID.randomUUID(), NOW.plusMillis(100), NOW.plusSeconds(5)));
    assertThatThrownBy(() -> acquirer(pacer(), shortGrant).acquire("rgm", job, "core", key))
        .isInstanceOf(GitHubRateLimitedException.class);

    GitHubBudgetClient down = mock(GitHubBudgetClient.class);
    when(down.acquire(anyString(), any(), any(), anyString(), anyString()))
        .thenThrow(new IllegalStateException("budget down"));
    assertThatThrownBy(() -> acquirer(pacer(), down).acquire("rgm", job, "core", key))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error ->
            assertThat(((GitHubRequestFailureException) error).status())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value()));

    GitHubBudgetClient forbidden = mock(GitHubBudgetClient.class);
    when(forbidden.acquire(anyString(), any(), any(), anyString(), anyString()))
        .thenThrow(new GitHubRequestFailureException(HttpStatus.FORBIDDEN.value()));
    assertThatThrownBy(() -> acquirer(pacer(), forbidden).acquire("rgm", job, "core", key))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error ->
            assertThat(((GitHubRequestFailureException) error).status())
                .isEqualTo(HttpStatus.FORBIDDEN.value()));
  }

  @Test
  void usableGrantIsActivatedAndLocalPermitSurvivesUntilClose() {
    UUID permitId = UUID.randomUUID();
    Instant leasedUntil = NOW.plusSeconds(60);
    AtomicBoolean localClosed = new AtomicBoolean();
    GitHubBudgetClient budget = mock(GitHubBudgetClient.class);
    when(budget.acquire(anyString(), any(), any(), anyString(), anyString()))
        .thenReturn(new GitHubBudgetGrant(permitId, leasedUntil, null));
    GitHubPermitAcquirer.Acquired acquired =
        acquirer(pacer(), budget).acquire("rgm", job, "core", key);
    assertThat(acquired.grant().permitId()).isEqualTo(permitId);
    CredentialedGitHubRequest.Permit local = acquired.local();
    local.close();
    local.close();
    localClosed.set(true);
    assertThat(localClosed).isTrue();
  }

  @Test
  void systemSharedClassificationIdentityIsPassedToBudget() {
    JobRequest accessJob =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            TaskType.CHECK_GITHUB_ACCESS,
            new RepositoryTarget("202", "owner", "repo"),
            LocalDate.of(2030, 1, 1),
            1,
            new Parameters("orbit", null, null, null, null, null),
            "results",
            NOW.plusSeconds(600),
            new AuthorizationScope("ctx", "main"));
    GitHubQuotaKey classification =
        new GitHubQuotaKey("rgm", "main", QuotaIdentityPolicy.SHARED_CLASSIFICATION);
    UUID permitId = UUID.randomUUID();
    GitHubBudgetClient budget = mock(GitHubBudgetClient.class);
    when(budget.acquire(anyString(), any(), any(), anyString(), anyString()))
        .thenReturn(new GitHubBudgetGrant(permitId, NOW.plusSeconds(60), null));

    GitHubPermitAcquirer.Acquired acquired =
        acquirer(pacer(), budget).acquire("rgm", accessJob, "core", classification);
    assertThat(acquired.grant().permitId()).isEqualTo(permitId);

    verify(budget)
        .acquire(
            eq("rgm"),
            any(),
            eq(accessJob.attemptId()),
            eq("core"),
            eq(QuotaIdentityPolicy.SHARED_CLASSIFICATION));
  }

  @Test
  void unscopedAuthorizationIsUnavailable() {
    JobRequest unscoped =
        new JobRequest(
            VERSION,
            job.requestId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            job.repository(),
            job.businessDate(),
            1,
            job.parameters(),
            job.destinationRef(),
            job.deadlineAt());
    GitHubPermitAcquirer acquirer = acquirer(pacer(), mock(GitHubBudgetClient.class));
    assertThatThrownBy(() -> acquirer.acquire("rgm", unscoped, "core", key))
        .isInstanceOf(CredentialUnavailableException.class);
  }
}
