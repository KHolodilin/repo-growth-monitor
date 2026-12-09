package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.GitHubRequestFailureException;
import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.PacingSettings;
import java.time.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GitHubPermitAcquirerTest {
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
          Instant.now().plusSeconds(600),
          new AuthorizationScope("ctx", "main"));

  GitHubQuotaKey key = new GitHubQuotaKey("rgm", "main", "202");

  private LocalGitHubPacer pacer() {
    return new LocalGitHubPacer(
        new PacingSettings(1, Duration.ofMillis(1), Duration.ofMillis(1), Duration.ofMillis(1)));
  }

  private GitHubPermitAcquirer acquirer(
      LocalGitHubPacer pacer,
      java.util.function.BiFunction<String, Object, GitHubBudgetGrant> post,
      GitHubPermitAcquirer.Activator activate) {
    return new GitHubPermitAcquirer(
        "rgm", job, "core", pacer, Duration.ofSeconds(1), post, activate, () -> {});
  }

  @Test
  void mismatchedQuotaKeyIsUnavailableBeforePacing() {
    GitHubPermitAcquirer acquirer =
        acquirer(
            pacer(),
            (action, body) -> {
              throw new AssertionError("must not acquire");
            },
            (grant, local) -> local);
    assertThatThrownBy(() -> acquirer.acquire(new GitHubQuotaKey("other", "main", "202")))
        .isInstanceOf(CredentialUnavailableException.class);
    assertThatThrownBy(() -> acquirer.acquire(new GitHubQuotaKey("rgm", "wrong", "202")))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  @Test
  void localPacingExhaustionSurfacesAsTooManyRequests() {
    LocalGitHubPacer slow =
        new LocalGitHubPacer(
            new PacingSettings(1, Duration.ofHours(1), Duration.ofHours(1), Duration.ofHours(1)));
    CredentialedGitHubRequest.Permit held = slow.tryAcquire("rgm:202", "core").orElseThrow();
    GitHubPermitAcquirer blocked =
        acquirer(
            slow,
            (action, body) -> {
              throw new AssertionError("budget must not be called");
            },
            (grant, local) -> local);
    assertThatThrownBy(() -> blocked.acquire(key))
        .isInstanceOf(GitHubRequestFailureException.class)
        .extracting(error -> ((GitHubRequestFailureException) error).status())
        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    held.close();
  }

  @Test
  void shortOrMissingGrantsCloseTheLocalPermitAndMapToFailures() {
    assertThatThrownBy(
            () -> acquirer(pacer(), (action, body) -> null, (grant, local) -> local).acquire(key))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error ->
            assertThat(((GitHubRequestFailureException) error).status())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value()));

    assertThatThrownBy(() ->
            acquirer(
                    pacer(),
                    (action, body) ->
                        new GitHubBudgetGrant(
                            UUID.randomUUID(),
                            Instant.now().plusMillis(100),
                            Instant.now().plusSeconds(5)),
                    (grant, local) -> local)
                .acquire(key))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error ->
            assertThat(((GitHubRequestFailureException) error).status())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value()));

    assertThatThrownBy(() ->
            acquirer(
                    pacer(),
                    (action, body) -> {
                      throw new IllegalStateException("budget down");
                    },
                    (grant, local) -> local)
                .acquire(key))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error ->
            assertThat(((GitHubRequestFailureException) error).status())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value()));

    assertThatThrownBy(() ->
            acquirer(
                    pacer(),
                    (action, body) -> {
                      throw new GitHubRequestFailureException(HttpStatus.FORBIDDEN.value());
                    },
                    (grant, local) -> local)
                .acquire(key))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error ->
            assertThat(((GitHubRequestFailureException) error).status())
                .isEqualTo(HttpStatus.FORBIDDEN.value()));
  }

  @Test
  void usableGrantIsActivatedAndLocalPermitSurvivesUntilClose() {
    UUID permitId = UUID.randomUUID();
    Instant leasedUntil = Instant.now().plusSeconds(60);
    AtomicReference<GitHubBudgetGrant> seen = new AtomicReference<>();
    AtomicBoolean localClosed = new AtomicBoolean();
    CredentialedGitHubRequest.Permit activated =
        acquirer(
                pacer(),
                (action, body) -> {
                  assertThat(action).isEqualTo("acquire");
                  return new GitHubBudgetGrant(permitId, leasedUntil, null);
                },
                (grant, local) -> {
                  seen.set(grant);
                  return () -> {
                    localClosed.set(true);
                    local.close();
                  };
                })
            .acquire(key);
    assertThat(seen.get().permitId()).isEqualTo(permitId);
    activated.close();
    assertThat(localClosed).isTrue();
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
    GitHubPermitAcquirer acquirer =
        new GitHubPermitAcquirer(
            "rgm",
            unscoped,
            "core",
            pacer(),
            Duration.ofSeconds(1),
            (a, b) -> null,
            (grant, local) -> local,
            () -> {});
    assertThatThrownBy(() -> acquirer.acquire(key))
        .isInstanceOf(CredentialUnavailableException.class);
  }
}
