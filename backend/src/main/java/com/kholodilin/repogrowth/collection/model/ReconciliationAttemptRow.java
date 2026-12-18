package com.kholodilin.repogrowth.collection.model;

import java.time.Instant;
import java.util.UUID;

/** In-flight attempt selected for node health reconciliation. */
public record ReconciliationAttemptRow(
    UUID publicId,
    UUID jobId,
    UUID collectorJobId,
    String nodeKey,
    String pool,
    String endpoint,
    Instant deadlineAt,
    String lastCollectorState,
    String dispatchState) {}
