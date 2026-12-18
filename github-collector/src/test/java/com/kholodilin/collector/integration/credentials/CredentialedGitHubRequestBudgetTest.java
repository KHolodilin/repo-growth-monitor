package com.kholodilin.collector.integration.credentials;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Collector-owned buckets: classify once, then charge the learned identity. */
class CredentialedGitHubRequestBudgetTest {

  @Test
  void knownBucketKeepsItsIdentity() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease();
    QuotaBucketRegistry buckets = mock(QuotaBucketRegistry.class);
    when(buckets.find("owner-2", "1")).thenReturn(Optional.of("github:user:7"));
    CredentialedGitHubRequest client =
        new CredentialedGitHubRequest(
            mock(CredentialCache.class),
            key -> () -> {},
            buckets,
            mock(QuotaIdentityResolver.class));
    assertThat(client.budgetIdentityFor("rgm", job, lease)).isEqualTo("github:user:7");
  }

  @Test
  void unclassifiedAccessCheckUsesSharedClassificationWithoutClassify() {
    JobRequest job = job(TaskType.CHECK_GITHUB_ACCESS);
    CredentialLease lease = lease();
    QuotaBucketRegistry buckets = mock(QuotaBucketRegistry.class);
    when(buckets.find(anyString(), anyString())).thenReturn(Optional.empty());
    QuotaIdentityResolver classifier = mock(QuotaIdentityResolver.class);
    CredentialedGitHubRequest client =
        new CredentialedGitHubRequest(
            mock(CredentialCache.class), key -> () -> {}, buckets, classifier);
    assertThat(client.budgetIdentityFor("rgm", job, lease))
        .isEqualTo(QuotaIdentityPolicy.SHARED_CLASSIFICATION);
    verify(classifier, org.mockito.Mockito.never())
        .ensure(anyString(), any(), anyString(), anyString(), anyString());
  }

  @Test
  void ordinaryJobClassifiesWhenBucketUnknown() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease();
    QuotaBucketRegistry buckets = mock(QuotaBucketRegistry.class);
    when(buckets.find("owner-2", "1")).thenReturn(Optional.empty());
    QuotaIdentityResolver classifier = mock(QuotaIdentityResolver.class);
    when(classifier.ensure(eq("rgm"), eq(job), eq("owner-2"), eq("1"), eq("secret")))
        .thenReturn("github:user:42");
    CredentialedGitHubRequest client =
        new CredentialedGitHubRequest(
            mock(CredentialCache.class), key -> () -> {}, buckets, classifier);
    assertThat(client.budgetIdentityFor("rgm", job, lease)).isEqualTo("github:user:42");
  }

  @Test
  void executeChargesSharedClassificationForUnclassifiedAccessCheck() {
    JobRequest job = job(TaskType.CHECK_GITHUB_ACCESS);
    CredentialLease lease = lease();
    CredentialCache cache = mock(CredentialCache.class);
    when(cache.get(anyString(), any())).thenReturn(lease);
    QuotaBucketRegistry buckets = mock(QuotaBucketRegistry.class);
    when(buckets.find(anyString(), anyString())).thenReturn(Optional.empty());
    AtomicReference<GitHubQuotaKey> seen = new AtomicReference<>();
    CredentialedGitHubRequest client =
        new CredentialedGitHubRequest(
            cache,
            key -> {
              seen.set(key);
              return () -> {};
            },
            buckets,
            mock(QuotaIdentityResolver.class));
    String result =
        client.execute("rgm", job, (CredentialedGitHubRequest.Call<String>) token -> "ok");
    assertThat(result).isEqualTo("ok");
    assertThat(seen.get().quotaIdentity()).isEqualTo(QuotaIdentityPolicy.SHARED_CLASSIFICATION);
    assertThat(seen.get().credentialRef()).isEqualTo("owner-2");
  }

  @Test
  void unexpectedRuntimeFromCallBecomesTransportFailure() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease();
    CredentialCache cache = mock(CredentialCache.class);
    when(cache.get(anyString(), any())).thenReturn(lease);
    QuotaBucketRegistry buckets = mock(QuotaBucketRegistry.class);
    when(buckets.find("owner-2", "1")).thenReturn(Optional.of("github:user:7"));
    CredentialedGitHubRequest client =
        new CredentialedGitHubRequest(
            cache, key -> () -> {}, buckets, mock(QuotaIdentityResolver.class));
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

  private static CredentialLease lease() {
    return new CredentialLease(
        VERSION, "ctx", "owner-2", "1", "secret", null, Instant.parse("2030-01-01T12:00:00Z"));
  }
}
