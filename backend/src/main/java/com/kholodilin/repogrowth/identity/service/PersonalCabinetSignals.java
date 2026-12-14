package com.kholodilin.repogrowth.identity.service;

/**
 * Identity-facing port for personal-cabinet tip signals on {@code /api/v1/me}. Implemented by the
 * credentials module so identity does not depend on credentials types.
 */
public interface PersonalCabinetSignals {

  boolean githubAccessConfigured(long userId);

  int trackedRepositoryCount(long userId);
}
