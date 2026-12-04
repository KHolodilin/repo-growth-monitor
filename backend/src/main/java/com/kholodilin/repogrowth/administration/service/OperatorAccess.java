package com.kholodilin.repogrowth.administration.service;

import java.util.Set;

/**
 * Caller checks administration needs from identity. Implemented by identity so administration never
 * imports identity types.
 */
public interface OperatorAccess {

  /** Admins may see private/internal repositories; guests and USER may not. */
  boolean canSeePrivateRepositories();

  /** Throws 401 for anonymous callers and 403 for authenticated non-operators. */
  void requireMutate(long repositoryId);

  /** Application user id of an authenticated request's principal. */
  long userId(Object principal);

  /**
   * Owner ids the current caller may administer via {@code owner_admin} assignment. Empty when
   * unauthenticated or when the caller has no assignments (instance {@code ADMIN} alone is not
   * enough).
   */
  Set<Long> assignedOwnerIds();

  /** Verifies the current caller may administer {@code ownerId}. Foreign owners surface as 404. */
  void requireOwnerAdmin(long ownerId);
}
