package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.model.CredentialMapping;
import com.kholodilin.collector.model.CredentialProjectKey;
import com.kholodilin.collector.model.CredentialSecret;
import com.kholodilin.collector.model.CredentialSecretKey;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.CredentialVersionChangedException;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;

/** Looks up a live credential lease through the bounded project/secret caches. */
@RequiredArgsConstructor
final class CredentialCacheReader {
  private final CredentialCacheStore store;
  private final CredentialSecretFetcher fetcher;
  private final Consumer<CredentialProjectKey> allowed;

  CredentialLease get(String origin, JobRequest job, CredentialProjectKey project) {
    allowed.accept(project);
    // Eviction of a secret may leave a harmless mapping: reload through the authority rather than
    // guessing.
    for (int i = 0; i < 2; i++) {
      CredentialLease lease = attempt(origin, job, project);
      if (lease != null) {
        return lease;
      }
    }
    throw new CredentialUnavailableException();
  }

  private CredentialLease attempt(String origin, JobRequest job, CredentialProjectKey project) {
    CredentialMapping mapping = store.projects.get(project, p -> fetcher.load(p, job));
    allowed.accept(project);
    if (mapping.secret() == null) {
      throw new CredentialUnavailableException();
    }
    CredentialSecret secret = store.secrets.getIfPresent(mapping.secret());
    if (secret == null) {
      secret = loadMissing(origin, job, project, mapping);
      if (secret == null) {
        return null;
      }
    }
    if (usable(secret, mapping.secret())) {
      return secret.lease();
    }
    store.projects.asMap().remove(project, mapping);
    return null;
  }

  private CredentialSecret loadMissing(
      String origin, JobRequest job, CredentialProjectKey project, CredentialMapping mapping) {
    try {
      return store.secrets.get(
          mapping.secret(),
          key -> {
            CredentialSecret fresh = fetcher.fetch(project, job);
            if (!key.equals(CredentialSecretFetcher.key(origin, fresh.lease()))) {
              throw new CredentialVersionChangedException();
            }
            return fresh;
          });
    } catch (CredentialVersionChangedException changed) {
      store.projects.asMap().remove(project, mapping);
      return null;
    } catch (RuntimeException failed) {
      store.projects.put(
          project,
          new CredentialMapping(null, store.clock.instant().plus(store.settings.failureBackoff())));
      throw new CredentialUnavailableException();
    }
  }

  private boolean usable(CredentialSecret secret, CredentialSecretKey key) {
    return secret != null
        && secret.until().isAfter(store.clock.instant())
        && !store.rejected.contains(key);
  }
}
