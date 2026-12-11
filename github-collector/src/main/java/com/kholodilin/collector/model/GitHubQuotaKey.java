package com.kholodilin.collector.model;

/** Quota identity for a credentialed GitHub call. */
public record GitHubQuotaKey(String origin, String credentialRef, String quotaIdentity) {
  public GitHubQuotaKey(String origin, String credentialRef) {
    this(origin, credentialRef, "github:unclassified");
  }
}
