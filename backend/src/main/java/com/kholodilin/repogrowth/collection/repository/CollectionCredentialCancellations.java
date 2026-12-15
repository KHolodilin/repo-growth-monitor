package com.kholodilin.repogrowth.collection.repository;

/**
 * Collection-internal persistence port for credential-driven cancellation. Callers own ordering
 * (attempts, then blockDispatch, then tasks, then requests) and the surrounding transaction.
 */
public interface CollectionCredentialCancellations {
  int cancelActiveAttemptsForCredentialRef(String credentialRef);

  int blockDispatchForCredentialRef(String credentialRef);

  int cancelActiveTasksForCredentialRef(String credentialRef);

  int cancelActiveRequestsForCredentialRef(String credentialRef);

  int cancelActiveAttemptsForOwnerRepositories(long ownerId);

  int blockDispatchForOwnerRepositories(long ownerId);

  int cancelActiveTasksForOwnerRepositories(long ownerId);

  int cancelActiveRequestsForOwnerRepositories(long ownerId);
}
