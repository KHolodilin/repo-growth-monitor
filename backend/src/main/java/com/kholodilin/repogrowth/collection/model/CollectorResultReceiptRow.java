package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Existing collector result receipt locked for idempotent replay. */
public record CollectorResultReceiptRow(
    UUID eventId, UUID attemptId, String payloadHash, String outcome) {}
