package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.model.*;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Execution primitive for assigned GitHub calls. Quota buckets live on the collector; the vault
 * lease supplies the secret only.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class CredentialedGitHubRequest {
  public interface Permit extends AutoCloseable {
    @Override
    void close();
  }

  @FunctionalInterface
  public interface RequestGate {
    Permit acquire(GitHubQuotaKey key);
  }

  @FunctionalInterface
  public interface Call<T> {
    T execute(String token);
  }

  private final CredentialCache cache;
  private final RequestGate gate;
  private final QuotaBucketRegistry buckets;
  private final QuotaIdentityResolver classifier;

  /**
   * Runs {@code call}; transport failures surface only as semantic {@link GitHubSourceException}.
   */
  public <T> T execute(String origin, JobRequest job, Call<T> call) {
    try {
      return attempt(origin, job, call);
    } catch (GitHubRequestFailureException failure) {
      throw failure.toSemantic();
    }
  }

  private <T> T attempt(String origin, JobRequest job, Call<T> call) {
    CredentialLease lease = cache.get(origin, job);
    logLeaseReady(origin, job, lease);
    try {
      return invoke(origin, job, lease, call);
    } catch (GitHubRequestFailureException error) {
      return retryAfterUnauthorized(origin, job, lease, call, error);
    }
  }

  private <T> T retryAfterUnauthorized(
      String origin,
      JobRequest job,
      CredentialLease lease,
      Call<T> call,
      GitHubRequestFailureException error) {
    if (error.status() != 401) {
      throw error;
    }
    // Same-version 401 (no newer lease) must surface as authentication failure, not an
    // indefinite CREDENTIAL_UNAVAILABLE defer — access checks need TOKEN_REJECTED.
    CredentialLease refreshed;
    try {
      refreshed = cache.refreshRejected(origin, job, lease);
    } catch (CredentialUnavailableException denied) {
      throw error;
    }
    try {
      return invoke(origin, job, refreshed, call);
    } catch (GitHubRequestFailureException second) {
      if (second.status() == 401) {
        cache.reject(origin, refreshed);
      }
      throw second;
    }
  }

  private static void logLeaseReady(String origin, JobRequest job, CredentialLease lease) {
    log.debug(
        "Credential lease ready origin={} credentialRef={} repositoryId={} jobType={}",
        origin,
        lease.credentialRef(),
        repositoryId(job),
        job.type());
  }

  private static String repositoryId(JobRequest job) {
    return job.repository() == null ? null : job.repository().githubId();
  }

  private <T> T invoke(String origin, JobRequest job, CredentialLease lease, Call<T> call) {
    String identity = budgetIdentityFor(origin, job, lease);
    try (Permit _ = gate.acquire(new GitHubQuotaKey(origin, lease.credentialRef(), identity))) {
      return call.execute(lease.token());
    } catch (GitHubRequestFailureException
        | GitHubSourceException
        | CredentialUnavailableException
        | BindingMissingException
        | ConditionalGetMustRefetchException error) {
      // A quota deferral, a decided semantic failure, or a 304 that still needs its own GET must
      // reach the caller unchanged. Wrapping it as HTTP 0 becomes SOURCE_UNAVAILABLE.
      throw error;
    } catch (RuntimeException error) {
      throw new GitHubRequestFailureException(0);
    }
  }

  /**
   * Ordinary jobs classify an unknown credential once ({@code GET /user}) then collect. Access
   * checks charge the shared classification probe so a bad PAT can still yield {@code
   * TOKEN_REJECTED} without minting a per-credential budget.
   */
  String budgetIdentityFor(String origin, JobRequest job, CredentialLease lease) {
    var known = buckets.find(lease.credentialRef(), lease.credentialVersion());
    if (known.isPresent() && QuotaIdentityPolicy.allowsIndependentBudget(known.get())) {
      log.debug(
          "budgetIdentityFor chose identity={} credentialRef={} jobType={}",
          known.get(),
          lease.credentialRef(),
          job.type());
      return known.get();
    }
    if (job.type() == TaskType.CHECK_GITHUB_ACCESS) {
      log.debug(
          "budgetIdentityFor remapped access-check to {} credentialRef={}",
          QuotaIdentityPolicy.SHARED_CLASSIFICATION,
          lease.credentialRef());
      return QuotaIdentityPolicy.SHARED_CLASSIFICATION;
    }
    String classified =
        classifier.ensure(
            origin, job, lease.credentialRef(), lease.credentialVersion(), lease.token());
    log.debug(
        "budgetIdentityFor classified identity={} credentialRef={} jobType={}",
        classified,
        lease.credentialRef(),
        job.type());
    return classified;
  }
}
