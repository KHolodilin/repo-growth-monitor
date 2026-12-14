package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.model.BindingMissingException;
import com.kholodilin.collector.model.CredentialMapping;
import com.kholodilin.collector.model.CredentialProjectKey;
import com.kholodilin.collector.model.CredentialSecret;
import com.kholodilin.collector.model.CredentialSecretKey;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.CredentialVersionChangedException;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Looks up a live credential lease through the bounded project/secret caches. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
public final class CredentialCacheReader {
  private final CredentialCacheStore store;
  private final CredentialSecretFetcher fetcher;

  public CredentialLease get(String origin, JobRequest job, CredentialProjectKey project) {
    store.requireAllowed(project);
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
    store.requireAllowed(project);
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
    } catch (BindingMissingException missing) {
      throw missing;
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
