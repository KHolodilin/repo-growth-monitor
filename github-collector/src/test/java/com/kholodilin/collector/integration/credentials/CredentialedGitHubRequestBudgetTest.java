package com.kholodilin.collector.integration.credentials;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.model.QuotaIdentityUnclassifiedException;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Unclassified PATs fail closed except access-check classification probes (TZ §6.1 / E05). */
class CredentialedGitHubRequestBudgetTest {

  @Test
  void classifiedLeaseKeepsItsIdentity() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease("github:user:7");
    assertThat(CredentialedGitHubRequest.budgetIdentityFor(job, lease)).isEqualTo("github:user:7");
  }

  @Test
  void unclassifiedAccessCheckUsesSharedClassification() {
    JobRequest job = job(TaskType.CHECK_GITHUB_ACCESS);
    CredentialLease lease = lease(QuotaIdentityPolicy.UNCLASSIFIED);
    assertThat(CredentialedGitHubRequest.budgetIdentityFor(job, lease))
        .isEqualTo(QuotaIdentityPolicy.SHARED_CLASSIFICATION);
  }

  @Test
  void unclassifiedOrdinaryJobFailsClosed() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease(QuotaIdentityPolicy.UNCLASSIFIED);
    assertThatThrownBy(() -> CredentialedGitHubRequest.budgetIdentityFor(job, lease))
        .isInstanceOf(QuotaIdentityUnclassifiedException.class)
        .satisfies(error -> {
          QuotaIdentityUnclassifiedException unclassified =
              (QuotaIdentityUnclassifiedException) error;
          assertThat(unclassified.code()).isEqualTo(QuotaIdentityUnclassifiedException.CODE);
          assertThat(unclassified.credentialRef()).isEqualTo("owner-2");
          assertThat(unclassified.jobType()).isEqualTo("STATS");
          assertThat(unclassified.getMessage())
              .contains("Token present")
              .contains("owner-2")
              .contains("STATS")
              .contains(QuotaIdentityPolicy.UNCLASSIFIED);
        });
  }

  @Test
  void blankQuotaIdentityOrdinaryJobIsUnclassified() {
    JobRequest job = job(TaskType.TOPIC_WATCH);
    CredentialLease lease = lease("  ");
    assertThatThrownBy(() -> CredentialedGitHubRequest.budgetIdentityFor(job, lease))
        .isInstanceOf(QuotaIdentityUnclassifiedException.class)
        .extracting(error -> ((QuotaIdentityUnclassifiedException) error).jobType())
        .isEqualTo("TOPIC_WATCH");
  }

  @Test
  void credentialPrefixedIdentityOrdinaryJobStaysUnavailable() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease("github:credential:local-existing-token");
    assertThatThrownBy(() -> CredentialedGitHubRequest.budgetIdentityFor(job, lease))
        .isInstanceOf(CredentialUnavailableException.class)
        .extracting(error -> ((CredentialUnavailableException) error).code())
        .isEqualTo(CredentialUnavailableException.CODE);
  }

  @Test
  void executeChargesSharedClassificationForUnclassifiedAccessCheck() {
    JobRequest job = job(TaskType.CHECK_GITHUB_ACCESS);
    CredentialLease lease = lease(QuotaIdentityPolicy.UNCLASSIFIED);
    CredentialCache cache = mock(CredentialCache.class);
    when(cache.get(anyString(), any())).thenReturn(lease);
    AtomicReference<GitHubQuotaKey> seen = new AtomicReference<>();
    CredentialedGitHubRequest client =
        new CredentialedGitHubRequest(
            cache,
            key -> {
              seen.set(key);
              return () -> {};
            });
    String result =
        client.execute("rgm", job, (CredentialedGitHubRequest.Call<String>) token -> "ok");
    assertThat(result).isEqualTo("ok");
    assertThat(seen.get().quotaIdentity()).isEqualTo(QuotaIdentityPolicy.SHARED_CLASSIFICATION);
    assertThat(seen.get().credentialRef()).isEqualTo("owner-2");
  }

  @Test
  void unexpectedRuntimeFromCallBecomesTransportFailure() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease("github:user:7");
    CredentialCache cache = mock(CredentialCache.class);
    when(cache.get(anyString(), any())).thenReturn(lease);
    CredentialedGitHubRequest client = new CredentialedGitHubRequest(cache, key -> () -> {});
    CredentialedGitHubRequest.Call<String> boom =
        token -> {
          throw new IllegalStateException("boom");
        };
    assertThatThrownBy(() -> client.execute("rgm", job, boom))
        .isInstanceOf(GitHubSourceUnavailableException.class);
  }

  private static JobRequest job(TaskType type) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("1", "o", "r"),
        LocalDate.of(2030, 1, 1),
        1,
        parametersFor(type),
        "rgm-results",
        Instant.parse("2030-01-01T12:00:00Z"),
        new AuthorizationScope("ctx", "owner-2"));
  }

  private static Parameters parametersFor(TaskType type) {
    if (type == TaskType.CHECK_GITHUB_ACCESS) {
      return new Parameters("orbit", null, null, null, null, null);
    }
    if (type == TaskType.TOPIC_WATCH) {
      return new Parameters(null, "github-traffic", null, null, null, null);
    }
    return Parameters.repository();
  }

  private static CredentialLease lease(String quotaIdentity) {
    return new CredentialLease(
        VERSION,
        "ctx",
        "owner-2",
        "1",
        "secret",
        null,
        Instant.parse("2030-01-01T12:00:00Z"),
        quotaIdentity);
  }
}
