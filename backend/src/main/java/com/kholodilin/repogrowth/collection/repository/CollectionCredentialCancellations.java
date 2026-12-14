package com.kholodilin.repogrowth.collection.repository;

/**
 * Collection-internal persistence port for credential-driven cancellation. Callers own ordering
 * (attempts, then tasks, then requests) and the surrounding transaction.
 */
public interface CollectionCredentialCancellations {
  int cancelActiveAttemptsForCredentialRef(String credentialRef);

  int cancelActiveTasksForCredentialRef(String credentialRef);

  int cancelActiveRequestsForCredentialRef(String credentialRef);

  int cancelActiveAttemptsForOwnerRepositories(long ownerId);

  int cancelActiveTasksForOwnerRepositories(long ownerId);

  int cancelActiveRequestsForOwnerRepositories(long ownerId);
}
