package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.model.*;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Execution primitive for #215. A real limiter gate must be supplied by #214; there is no bypass
 * bean.
 */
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
    try {
      return invoke(origin, job, lease, call);
    } catch (GitHubRequestFailureException error) {
      if (error.status() != 401) throw error;
      // Same-version 401 (no newer lease) must surface as authentication failure, not an
      // indefinite CREDENTIAL_UNAVAILABLE defer — access checks need TOKEN_REJECTED.
      try {
        lease = cache.refreshRejected(origin, job, lease);
      } catch (CredentialUnavailableException denied) {
        throw error;
      }
      try {
        return invoke(origin, job, lease, call);
      } catch (GitHubRequestFailureException second) {
        if (second.status() == 401) cache.reject(origin, lease);
        throw second;
      }
    }
  }

  private <T> T invoke(String origin, JobRequest job, CredentialLease lease, Call<T> call) {
    String identity = budgetIdentityFor(job, lease);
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
   * Ordinary jobs fail closed on unclassified / {@code github:credential:*} identities. Access
   * checks instead charge the shared classification probe so a bad PAT can still yield {@code
   * TOKEN_REJECTED} without minting a per-credential budget (TZ §6.1).
   */
  static String budgetIdentityFor(JobRequest job, CredentialLease lease) {
    String identity = lease.quotaIdentity();
    if (QuotaIdentityPolicy.allowsIndependentBudget(identity)) {
      return identity;
    }
    if (job.type() == TaskType.CHECK_GITHUB_ACCESS) {
      return QuotaIdentityPolicy.SHARED_CLASSIFICATION;
    }
    throw new CredentialUnavailableException();
  }
}
