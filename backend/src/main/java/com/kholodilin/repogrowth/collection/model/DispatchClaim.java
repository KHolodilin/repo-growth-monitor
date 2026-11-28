package com.kholodilin.repogrowth.collection.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Claimed pending collector dispatch ready for transport. Payload stays opaque JSON; identity
 * fields are extracted once at claim time so {@code collection.model} never depends on collector
 * protocol DTOs.
 */
public record DispatchClaim(
    long id,
    String owner,
    long generation,
    String nodeKey,
    String endpoint,
    String requestJson,
    UUID requestId,
    UUID jobId,
    UUID attemptId,
    Instant deadlineAt,
    int sendCount) {}
