package com.kholodilin.collector.integration.credentials;

import com.github.benmanes.caffeine.cache.Cache;
import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.Mapping;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.ProjectKey;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.Secret;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.function.Consumer;

/** Resolves and caches a credential secret for one project mapping. */
final class CredentialSecretFetcher {
  private final CredentialResolver resolver;
  private final CredentialSettings settings;
  private final Clock clock;
  private final Cache<CredentialCache.SecretKey, Secret> secrets;
  private final Set<CredentialCache.SecretKey> rejected;
  private final Consumer<ProjectKey> allowed;

  CredentialSecretFetcher(
      CredentialResolver resolver,
      CredentialSettings settings,
      Clock clock,
      Cache<CredentialCache.SecretKey, Secret> secrets,
      Set<CredentialCache.SecretKey> rejected,
      Consumer<ProjectKey> allowed) {
    this.resolver = resolver;
    this.settings = settings;
    this.clock = clock;
    this.secrets = secrets;
    this.rejected = rejected;
    this.allowed = allowed;
  }

  Mapping load(ProjectKey project, JobRequest job) {
    try {
      Secret secret = fetch(project, job);
      CredentialCache.SecretKey key = key(project.origin(), secret.lease());
      secrets.put(key, secret);
      return new Mapping(key, secret.until());
    } catch (RuntimeException error) {
      return new Mapping(null, clock.instant().plus(settings.failureBackoff()));
    }
  }

  Secret fetch(ProjectKey project, JobRequest job) {
    try {
      allowed.accept(project);
      CredentialLease lease = resolve(project, job);
      requireMatching(project, lease);
      Instant until = window(lease, job.deadlineAt());
      if (!until.isAfter(clock.instant())) {
        throw new CredentialUnavailableException();
      }
      allowed.accept(project);
      return new Secret(lease, until);
    } catch (RuntimeException error) {
      throw new CredentialUnavailableException();
    }
  }

  private CredentialLease resolve(ProjectKey project, JobRequest job) {
    return resolver.resolve(
        project.origin(),
        new CredentialRequest(CollectorProtocol.VERSION, job.jobId(), job.attemptId()));
  }

  private void requireMatching(ProjectKey project, CredentialLease lease) {
    if (!project.context().equals(lease.authorizationContext())
        || !project.ref().equals(lease.credentialRef())
        || rejected.contains(key(project.origin(), lease))) {
      throw new CredentialUnavailableException();
    }
  }

  private Instant window(CredentialLease lease, Instant deadline) {
    Instant until = clock.instant().plus(settings.ttl());
    if (until.isAfter(lease.cacheValidUntil())) {
      until = lease.cacheValidUntil();
    }
    if (lease.expiresAt() != null && until.isAfter(lease.expiresAt())) {
      until = lease.expiresAt();
    }
    if (until.isAfter(deadline)) {
      until = deadline;
    }
    return until;
  }

  static CredentialCache.SecretKey key(String origin, CredentialLease lease) {
    return new CredentialCache.SecretKey(
        origin, lease.authorizationContext(), lease.credentialRef(), lease.credentialVersion());
  }
}
