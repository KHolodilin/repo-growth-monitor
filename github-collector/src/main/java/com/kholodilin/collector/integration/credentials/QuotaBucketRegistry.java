package com.kholodilin.collector.integration.credentials;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Process-local credentialRef+version → GitHub quota bucket mapping. Populated by classification
 * ({@code GET /user}); never stored in the backend vault.
 */
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class QuotaBucketRegistry {
  private final ConcurrentHashMap<String, String> buckets = new ConcurrentHashMap<>();

  public Optional<String> find(String credentialRef, String credentialVersion) {
    String mapped = buckets.get(key(credentialRef, credentialVersion));
    return mapped == null || mapped.isBlank() ? Optional.empty() : Optional.of(mapped);
  }

  public void put(String credentialRef, String credentialVersion, String quotaIdentity) {
    Objects.requireNonNull(quotaIdentity, "quotaIdentity");
    if (quotaIdentity.isBlank()) {
      throw new IllegalArgumentException("quotaIdentity");
    }
    buckets.put(key(credentialRef, credentialVersion), quotaIdentity);
  }

  private static String key(String credentialRef, String credentialVersion) {
    Objects.requireNonNull(credentialRef, "credentialRef");
    Objects.requireNonNull(credentialVersion, "credentialVersion");
    return credentialRef + '\u0000' + credentialVersion;
  }
}
