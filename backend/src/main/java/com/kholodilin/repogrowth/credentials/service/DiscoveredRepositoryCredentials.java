package com.kholodilin.repogrowth.credentials.service;

/**
 * Credential-owned contract for attaching a discovered repository to the credential that found it:
 * personal credentials gain a membership, other credentials gain a repository binding. Collection
 * consumes this port; credentials never depends on collection.
 */
public interface DiscoveredRepositoryCredentials {
  void attachDiscovered(long repositoryId, String credentialRef);
}
