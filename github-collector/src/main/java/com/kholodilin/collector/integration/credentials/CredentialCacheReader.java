package com.kholodilin.collector.integration.credentials;

import com.github.benmanes.caffeine.cache.Cache;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.Mapping;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.ProjectKey;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.Secret;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.VersionChanged;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import java.time.Clock;
import java.util.Set;
import java.util.function.Consumer;

/** Looks up a live credential lease through the bounded project/secret caches. */
final class CredentialCacheReader {
  private final Cache<ProjectKey, Mapping> projects;
  private final Cache<CredentialCache.SecretKey, Secret> secrets;
  private final Set<CredentialCache.SecretKey> rejected;
  private final CredentialSettings settings;
  private final Clock clock;
  private final CredentialSecretFetcher fetcher;
  private final Consumer<ProjectKey> allowed;

  CredentialCacheReader(
      Cache<ProjectKey, Mapping> projects,
      Cache<CredentialCache.SecretKey, Secret> secrets,
      Set<CredentialCache.SecretKey> rejected,
      CredentialSettings settings,
      Clock clock,
      CredentialSecretFetcher fetcher,
      Consumer<ProjectKey> allowed) {
    this.projects = projects;
    this.secrets = secrets;
    this.rejected = rejected;
    this.settings = settings;
    this.clock = clock;
    this.fetcher = fetcher;
    this.allowed = allowed;
  }

  CredentialLease get(String origin, JobRequest job, ProjectKey project) {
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

  private CredentialLease attempt(String origin, JobRequest job, ProjectKey project) {
    Mapping mapping = projects.get(project, p -> fetcher.load(p, job));
    allowed.accept(project);
    if (mapping.secret() == null) {
      throw new CredentialUnavailableException();
    }
    Secret secret = secrets.getIfPresent(mapping.secret());
    if (secret == null) {
      secret = loadMissing(origin, job, project, mapping);
      if (secret == null) {
        return null;
      }
    }
    if (usable(secret, mapping.secret())) {
      return secret.lease();
    }
    projects.asMap().remove(project, mapping);
    return null;
  }

  private Secret loadMissing(String origin, JobRequest job, ProjectKey project, Mapping mapping) {
    try {
      return secrets.get(
          mapping.secret(),
          key -> {
            Secret fresh = fetcher.fetch(project, job);
            if (!key.equals(CredentialSecretFetcher.key(origin, fresh.lease()))) {
              throw new VersionChanged();
            }
            return fresh;
          });
    } catch (VersionChanged changed) {
      projects.asMap().remove(project, mapping);
      return null;
    } catch (RuntimeException failed) {
      projects.put(project, new Mapping(null, clock.instant().plus(settings.failureBackoff())));
      throw new CredentialUnavailableException();
    }
  }

  private boolean usable(Secret secret, CredentialCache.SecretKey key) {
    return secret != null && secret.until().isAfter(clock.instant()) && !rejected.contains(key);
  }
}
