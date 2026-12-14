package com.kholodilin.repogrowth.credentials.model;

import java.time.Instant;

/** Personal membership of a catalog repository in a user cabinet (view + credential binding). */
public record UserRepositoryMembership(
    long userId,
    long repositoryId,
    String credentialRef,
    boolean accountAccessible,
    Instant discoveredAt,
    Instant updatedAt) {}
