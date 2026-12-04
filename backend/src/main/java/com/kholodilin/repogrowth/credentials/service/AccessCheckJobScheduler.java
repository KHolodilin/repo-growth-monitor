package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import java.util.UUID;

/**
 * Collection-side scheduling port for owner GitHub access checks. Implemented in the collection
 * module so credentials never depends on collection repositories.
 */
public interface AccessCheckJobScheduler {

  record ScheduledJob(UUID requestId, UUID taskId, UUID attemptId) {}

  /** Acquires the access-check advisory lock. Must run inside an existing transaction. */
  void lockOwnerAccessCheck(long ownerId, long credentialVersion);

  /**
   * Enqueues a {@code CHECK_GITHUB_ACCESS} collection job for the owner credential. Must run inside
   * an existing transaction that already holds {@link #lockOwnerAccessCheck}.
   */
  ScheduledJob scheduleOwnerAccessCheck(
      long ownerId,
      String ownerLogin,
      String credentialRef,
      long credentialVersion,
      AuthorizationScope authority);

  /** Acquires the user access-check advisory lock. Must run inside an existing transaction. */
  void lockUserAccessCheck(long userId, long credentialVersion);

  /**
   * Enqueues a {@code CHECK_GITHUB_ACCESS} collection job for a personal user credential. Must run
   * inside an existing transaction that already holds {@link #lockUserAccessCheck}.
   */
  ScheduledJob scheduleUserAccessCheck(
      long userId,
      String githubLogin,
      String credentialRef,
      long credentialVersion,
      AuthorizationScope authority);
}
