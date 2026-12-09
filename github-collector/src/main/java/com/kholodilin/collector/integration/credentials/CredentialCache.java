package com.kholodilin.collector.integration.credentials;

import com.github.benmanes.caffeine.cache.*;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.ContextKey;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.Mapping;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.ProjectKey;
import com.kholodilin.collector.integration.credentials.CredentialCacheTypes.Secret;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-process bounded authorization mapping + separately bounded secret cache. Reads never extend
 * leases.
 */
public final class CredentialCache {
  public record SecretKey(String origin, String context, String ref, String version) {}

  private final Cache<ProjectKey, Mapping> projects;
  private final Cache<SecretKey, Secret> secrets;
  private final Set<SecretKey> rejected = ConcurrentHashMap.newKeySet();
  private final Set<ContextKey> revoked = ConcurrentHashMap.newKeySet();
  private volatile boolean quarantined;
  private final CredentialSettings settings;
  private final Clock clock;
  private final CredentialCacheReader reader;

  public CredentialCache(
      CredentialResolver resolver, CredentialSettings settings, Clock clock, Ticker ticker) {
    this.settings = settings;
    this.clock = clock;
    projects =
        Caffeine.newBuilder()
            .maximumSize(settings.maximumSize())
            .ticker(ticker)
            .expireAfter(
                new Expiry<ProjectKey, Mapping>() {
                  public long expireAfterCreate(ProjectKey key, Mapping value, long now) {
                    return remaining(value.until());
                  }

                  public long expireAfterUpdate(
                      ProjectKey key, Mapping value, long now, long current) {
                    return remaining(value.until());
                  }

                  public long expireAfterRead(
                      ProjectKey key, Mapping value, long now, long current) {
                    return current;
                  }
                })
            .build();
    secrets =
        Caffeine.newBuilder()
            .maximumSize(settings.maximumSize())
            .ticker(ticker)
            .expireAfter(
                new Expiry<SecretKey, Secret>() {
                  public long expireAfterCreate(SecretKey key, Secret value, long now) {
                    return remaining(value.until());
                  }

                  public long expireAfterUpdate(
                      SecretKey key, Secret value, long now, long current) {
                    return remaining(value.until());
                  }

                  public long expireAfterRead(SecretKey key, Secret value, long now, long current) {
                    return current;
                  }
                })
            .build();
    CredentialSecretFetcher fetcher =
        new CredentialSecretFetcher(resolver, settings, clock, secrets, rejected, this::allowed);
    reader =
        new CredentialCacheReader(
            projects, secrets, rejected, settings, clock, fetcher, this::allowed);
  }

  private long remaining(Instant until) {
    return Math.max(0, Duration.between(clock.instant(), until).toNanos());
  }

  private ProjectKey project(String origin, JobRequest job) {
    if (origin == null
        || origin.isBlank()
        || job.authorization() == null
        || !job.deadlineAt().isAfter(clock.instant())) {
      throw new CredentialUnavailableException();
    }
    return new ProjectKey(
        origin,
        job.repository() == null ? "discover" : job.repository().githubId(),
        job.authorization().context(),
        job.authorization().credentialRef());
  }

  private void allowed(ProjectKey project) {
    if (quarantined || revoked.contains(new ContextKey(project.origin(), project.context()))) {
      throw new CredentialUnavailableException();
    }
  }

  public CredentialLease get(String origin, JobRequest job) {
    return reader.get(origin, job, project(origin, job));
  }

  /** A stale 401 invalidates only the rejected version, never a newer credential. */
  public synchronized void reject(String origin, CredentialLease lease) {
    SecretKey key = CredentialSecretFetcher.key(origin, lease);
    if (!rejected.contains(key) && rejected.size() + revoked.size() >= settings.maximumRejected()) {
      quarantined = true;
    } else {
      rejected.add(key);
    }
    secrets.invalidate(key);
    projects.asMap().entrySet().removeIf(e -> key.equals(e.getValue().secret()));
  }

  public CredentialLease refreshRejected(
      String origin, JobRequest job, CredentialLease rejectedLease) {
    reject(origin, rejectedLease);
    return get(origin, job);
  }

  /** Explicit service-authenticated revocation; a rebind must issue a new authorization context. */
  public synchronized void invalidateContext(String origin, String context) {
    ContextKey key = new ContextKey(origin, context);
    if (!revoked.contains(key) && rejected.size() + revoked.size() >= settings.maximumRejected()) {
      quarantined = true;
    } else {
      revoked.add(key);
    }
    projects
        .asMap()
        .keySet()
        .removeIf(p -> p.origin().equals(origin) && p.context().equals(context));
    secrets
        .asMap()
        .keySet()
        .removeIf(k -> k.origin().equals(origin) && k.context().equals(context));
  }

  public long mappingSize() {
    projects.cleanUp();
    return projects.estimatedSize();
  }

  public long secretSize() {
    secrets.cleanUp();
    return secrets.estimatedSize();
  }
}
