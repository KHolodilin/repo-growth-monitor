package com.kholodilin.repogrowth.credentials.model;

import java.time.Instant;

/** Personal membership of a catalog repository in a user cabinet. */
public record UserRepositoryMembership(
    long userId,
    long repositoryId,
    boolean trackingEnabled,
    String credentialRef,
    boolean accountAccessible,
    Instant discoveredAt,
    Instant updatedAt) {}
