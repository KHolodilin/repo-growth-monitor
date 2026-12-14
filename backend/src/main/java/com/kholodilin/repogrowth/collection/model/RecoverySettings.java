package com.kholodilin.repogrowth.collection.model;

import java.time.Duration;

/** Plain, already validated node recovery settings. */
public record RecoverySettings(
    boolean enabled,
    Duration nodeInterval,
    Duration minimumAge,
    Duration stalledAfter,
    int failureThreshold,
    int batchSize,
    int maximumAttempts) {}
