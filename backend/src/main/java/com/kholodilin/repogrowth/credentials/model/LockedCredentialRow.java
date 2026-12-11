package com.kholodilin.repogrowth.credentials.model;

/** Credential row held under {@code FOR UPDATE} while ownership or versions change. */
public record LockedCredentialRow(
    long id,
    String ref,
    Long ownerId,
    Long userId,
    String name,
    String description,
    long currentVersion,
    boolean revoked,
    Long createdByUserId,
    String quotaIdentity) {}
