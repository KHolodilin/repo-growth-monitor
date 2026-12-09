package com.kholodilin.collector.integration.credentials;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Ticker;
import com.kholodilin.collector.model.CredentialContextKey;
import com.kholodilin.collector.model.CredentialMapping;
import com.kholodilin.collector.model.CredentialProjectKey;
import com.kholodilin.collector.model.CredentialSecret;
import com.kholodilin.collector.model.CredentialSecretKey;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/**
 * Shared mutable credential-cache state. Ops collaborators take this holder instead of a long
 * parameter list of maps and settings.
 */
@Slf4j
@Repository
@ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
public final class CredentialCacheStore {
  final Cache<CredentialProjectKey, CredentialMapping> projects;
  final Cache<CredentialSecretKey, CredentialSecret> secrets;
  final Set<CredentialSecretKey> rejected = ConcurrentHashMap.newKeySet();
  final Set<CredentialContextKey> revoked = ConcurrentHashMap.newKeySet();
  final CredentialSettings settings;
  final Clock clock;
  volatile boolean quarantined;

  public CredentialCacheStore(CredentialSettings settings, Clock clock, Ticker ticker) {
    this.settings = Objects.requireNonNull(settings, "settings");
    this.clock = Objects.requireNonNull(clock, "clock");
    Objects.requireNonNull(ticker, "ticker");
    this.projects =
        Caffeine.newBuilder()
            .maximumSize(settings.maximumSize())
            .ticker(ticker)
            .expireAfter(
                new Expiry<CredentialProjectKey, CredentialMapping>() {
                  public long expireAfterCreate(
                      CredentialProjectKey key, CredentialMapping value, long now) {
                    return remaining(value.until());
                  }

                  public long expireAfterUpdate(
                      CredentialProjectKey key, CredentialMapping value, long now, long current) {
                    return remaining(value.until());
                  }

                  public long expireAfterRead(
                      CredentialProjectKey key, CredentialMapping value, long now, long current) {
                    return current;
                  }
                })
            .build();
    this.secrets =
        Caffeine.newBuilder()
            .maximumSize(settings.maximumSize())
            .ticker(ticker)
            .expireAfter(
                new Expiry<CredentialSecretKey, CredentialSecret>() {
                  public long expireAfterCreate(
                      CredentialSecretKey key, CredentialSecret value, long now) {
                    return remaining(value.until());
                  }

                  public long expireAfterUpdate(
                      CredentialSecretKey key, CredentialSecret value, long now, long current) {
                    return remaining(value.until());
                  }

                  public long expireAfterRead(
                      CredentialSecretKey key, CredentialSecret value, long now, long current) {
                    return current;
                  }
                })
            .build();
  }

  /** Rejects work when the cache is quarantined or the authorization context was revoked. */
  public void requireAllowed(CredentialProjectKey project) {
    if (quarantined
        || revoked.contains(new CredentialContextKey(project.origin(), project.context()))) {
      log.warn(
          "Credential denied: quarantined={} revokedContext origin={} context={} githubId={}",
          quarantined,
          project.origin(),
          project.context(),
          project.githubId());
      throw new CredentialUnavailableException();
    }
  }

  long remaining(Instant until) {
    return Math.max(0, Duration.between(clock.instant(), until).toNanos());
  }
}
