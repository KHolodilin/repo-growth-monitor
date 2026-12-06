package com.kholodilin.repogrowth.credentials.model;

import java.time.Instant;

/** Non-secret tip metadata for a user-scoped vault credential. */
public record UserCredentialMetadata(
    String ref,
    long userId,
    String name,
    String description,
    long version,
    boolean revoked,
    Instant expiresAt,
    Long createdByUserId) {}
