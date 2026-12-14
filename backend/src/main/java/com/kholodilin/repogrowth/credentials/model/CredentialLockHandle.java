package com.kholodilin.repogrowth.credentials.model;

/** Locked vault credential identity used to append the next secret version. */
public record CredentialLockHandle(long id, long currentVersion, String quotaIdentity) {}
