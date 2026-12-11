package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Open search task eligible for cancellation. */
public record CancellableSearchTaskRow(long id, UUID currentAttemptId) {}
