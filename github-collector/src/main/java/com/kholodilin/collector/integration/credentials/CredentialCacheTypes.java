package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import java.time.Instant;

/** Package-private credential-cache records shared by {@link CredentialCache} collaborators. */
final class CredentialCacheTypes {
  private CredentialCacheTypes() {}

  record ProjectKey(String origin, String githubId, String context, String ref) {}

  record ContextKey(String origin, String context) {}

  record Mapping(CredentialCache.SecretKey secret, Instant until) {}

  record Secret(CredentialLease lease, Instant until) {
    @Override
    public String toString() {
      return "Secret[REDACTED]";
    }
  }

  static final class VersionChanged extends RuntimeException {}
}
