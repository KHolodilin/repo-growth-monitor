package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.model.BindingMissingException;
import com.kholodilin.collector.model.CredentialContextKey;
import com.kholodilin.collector.model.CredentialProjectKey;
import com.kholodilin.collector.model.CredentialSecretKey;
import com.kholodilin.collector.model.CredentialUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Per-process bounded authorization mapping + separately bounded secret cache. Reads never extend
 * leases.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
public final class CredentialCache {
  private final CredentialCacheStore store;
  private final CredentialCacheReader reader;

  private CredentialProjectKey project(String origin, JobRequest job) {
    if (origin == null
        || origin.isBlank()
        || job.authorization() == null
        || !job.deadlineAt().isAfter(store.clock.instant())) {
      log.warn(
          "Credential denied: invalid project scope originBlank={} auth={} deadlineOk={}",
          origin == null || origin.isBlank(),
          job.authorization() != null,
          job.deadlineAt() != null && job.deadlineAt().isAfter(store.clock.instant()));
      throw new CredentialUnavailableException();
    }
    return new CredentialProjectKey(
        origin,
        job.repository() == null ? "discover" : job.repository().githubId(),
        job.authorization().context(),
        job.authorization().credentialRef());
  }

  public CredentialLease get(String origin, JobRequest job) {
    try {
      return reader.get(origin, job, project(origin, job));
    } catch (CredentialUnavailableException denied) {
      log.warn(
          "Credential get denied origin={} jobId={} attemptId={}",
          origin,
          job.jobId(),
          job.attemptId());
      throw denied;
    } catch (BindingMissingException missing) {
      log.warn(
          "Credential get cancelled, binding number is missing origin={} jobId={} attemptId={}",
          origin,
          job.jobId(),
          job.attemptId());
      throw missing;
    } catch (RuntimeException error) {
      log.error(
          "Credential get failed origin={} jobId={} attemptId={}",
          origin,
          job.jobId(),
          job.attemptId(),
          error);
      throw error;
    }
  }

  /** A stale 401 invalidates only the rejected version, never a newer credential. */
  public synchronized void reject(String origin, CredentialLease lease) {
    CredentialSecretKey key = CredentialSecretFetcher.key(origin, lease);
    if (!store.rejected.contains(key)
        && store.rejected.size() + store.revoked.size() >= store.settings.maximumRejected()) {
      store.quarantined = true;
      log.error(
          "Credential cache quarantined after reject origin={} credentialRef={} version={}",
          origin,
          lease.credentialRef(),
          lease.credentialVersion());
    } else {
      store.rejected.add(key);
      log.warn(
          "Credential rejected origin={} credentialRef={} version={}",
          origin,
          lease.credentialRef(),
          lease.credentialVersion());
    }
    store.secrets.invalidate(key);
    store.projects.asMap().entrySet().removeIf(e -> key.equals(e.getValue().secret()));
  }

  public CredentialLease refreshRejected(
      String origin, JobRequest job, CredentialLease rejectedLease) {
    reject(origin, rejectedLease);
    return get(origin, job);
  }

  /** Explicit service-authenticated revocation; a rebind must issue a new authorization context. */
  public synchronized void invalidateContext(String origin, String context) {
    CredentialContextKey key = new CredentialContextKey(origin, context);
    if (!store.revoked.contains(key)
        && store.rejected.size() + store.revoked.size() >= store.settings.maximumRejected()) {
      store.quarantined = true;
      log.error(
          "Credential cache quarantined after context revoke origin={} context={}",
          origin,
          context);
    } else {
      store.revoked.add(key);
      log.warn("Credential context revoked origin={} context={}", origin, context);
    }
    store
        .projects
        .asMap()
        .keySet()
        .removeIf(p -> p.origin().equals(origin) && p.context().equals(context));
    store
        .secrets
        .asMap()
        .keySet()
        .removeIf(k -> k.origin().equals(origin) && k.context().equals(context));
  }

  public long mappingSize() {
    store.projects.cleanUp();
    return store.projects.estimatedSize();
  }

  public long secretSize() {
    store.secrets.cleanUp();
    return store.secrets.estimatedSize();
  }
}
