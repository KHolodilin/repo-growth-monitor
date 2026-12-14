package com.kholodilin.collector.integration.credentials;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Ticker;
import com.kholodilin.collector.model.CredentialMapping;
import com.kholodilin.collector.model.CredentialProjectKey;
import com.kholodilin.collector.model.CredentialSecret;
import com.kholodilin.collector.model.CredentialSecretKey;
import com.kholodilin.collector.model.CredentialSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** Builds typed Caffeine caches for credential mappings and secrets. */
public final class CredentialCacheFactory {
  private CredentialCacheFactory() {}

  public static Cache<CredentialProjectKey, CredentialMapping> projects(
      CredentialSettings settings, Clock clock, Ticker ticker) {
    return Caffeine.newBuilder()
        .maximumSize(settings.maximumSize())
        .ticker(ticker)
        .expireAfter(
            new Expiry<CredentialProjectKey, CredentialMapping>() {
              public long expireAfterCreate(
                  CredentialProjectKey key, CredentialMapping value, long now) {
                return remaining(clock, value.until());
              }

              public long expireAfterUpdate(
                  CredentialProjectKey key, CredentialMapping value, long now, long current) {
                return remaining(clock, value.until());
              }

              public long expireAfterRead(
                  CredentialProjectKey key, CredentialMapping value, long now, long current) {
                return current;
              }
            })
        .build();
  }

  public static Cache<CredentialSecretKey, CredentialSecret> secrets(
      CredentialSettings settings, Clock clock, Ticker ticker) {
    return Caffeine.newBuilder()
        .maximumSize(settings.maximumSize())
        .ticker(ticker)
        .expireAfter(
            new Expiry<CredentialSecretKey, CredentialSecret>() {
              public long expireAfterCreate(
                  CredentialSecretKey key, CredentialSecret value, long now) {
                return remaining(clock, value.until());
              }

              public long expireAfterUpdate(
                  CredentialSecretKey key, CredentialSecret value, long now, long current) {
                return remaining(clock, value.until());
              }

              public long expireAfterRead(
                  CredentialSecretKey key, CredentialSecret value, long now, long current) {
                return current;
              }
            })
        .build();
  }

  private static long remaining(Clock clock, Instant until) {
    return Math.max(0, Duration.between(clock.instant(), until).toNanos());
  }
}
