package com.kholodilin.repogrowth.administration.service;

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
}
