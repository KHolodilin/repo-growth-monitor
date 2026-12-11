package com.kholodilin.repogrowth.credentials.model;

import java.time.Instant;

/** Non-secret tip metadata for an owner-scoped vault credential. */
public record OwnerCredentialMetadata(
    String ref,
    long ownerId,
    String name,
    String description,
    long version,
    boolean revoked,
    Instant expiresAt,
    Long createdByUserId) {}
