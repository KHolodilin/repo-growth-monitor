package com.kholodilin.repogrowth.collection.model;

import java.time.Instant;

/** Locked attempt and dispatch envelope for reassignment decisions. */
public record RecoveryAttemptDispatchRow(
    String state,
    Instant assignedAt,
    int attemptNo,
    String pool,
    String nodeKey,
    String payloadJson) {}
