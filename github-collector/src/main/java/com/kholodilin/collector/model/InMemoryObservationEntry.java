package com.kholodilin.collector.model;

import java.time.Instant;

/** Process-local observation checkpoint payload for one key. */
public record InMemoryObservationEntry(String payload, int bytes, Instant observedAt) {}
