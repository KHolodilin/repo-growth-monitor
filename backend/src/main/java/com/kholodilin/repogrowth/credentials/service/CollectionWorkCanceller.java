package com.kholodilin.repogrowth.credentials.service;

/**
 * Collection-side cancellation port used when credentials are revoked. Implemented in the
 * collection module so credentials never depends on collection repositories.
 */
public interface CollectionWorkCanceller {

  /**
   * Cancels active collection requests, tasks and attempts tied to {@code credentialRef}. Must run
   * inside the caller's open transaction.
   */
  void cancelForCredentialRef(String credentialRef);

  /**
   * Cancels active collection work for every repository owned by {@code ownerId}. Must run inside
   * the caller's open transaction.
   */
  void cancelForOwnerRepositories(long ownerId);

  /**
   * Closes open tasks that still carry a superseded binding and, on an ACTIVE request, creates new
   * tasks with the current context. Must run inside the caller's open transaction after the new
   * binding is stored.
   */
  void replaceStaleRepositoryWork(long repositoryId);
}
