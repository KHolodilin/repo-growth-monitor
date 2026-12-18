package com.kholodilin.repogrowth.credentials.model;

import java.time.Instant;
import java.util.UUID;

/** Typed credential lease resolution row (no JDBC types). */
public record CredentialLeaseRow(
    UUID authorizationContext,
    String ref,
    long currentVersion,
    String keyId,
    byte[] nonce,
    byte[] ciphertext,
    Instant expiresAt,
    Instant deadlineAt) {}
