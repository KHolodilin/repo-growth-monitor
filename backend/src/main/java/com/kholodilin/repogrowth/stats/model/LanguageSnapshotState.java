package com.kholodilin.repogrowth.stats.model;

import java.time.Instant;

/** Per-repository language collection tip and last error metadata. */
public record LanguageSnapshotState(
    long repositoryId,
    Long latestSuccessSnapshotId,
    Instant lastAttemptAt,
    Instant lastSuccessAt,
    String lastErrorCode,
    String lastErrorMessage) {}
