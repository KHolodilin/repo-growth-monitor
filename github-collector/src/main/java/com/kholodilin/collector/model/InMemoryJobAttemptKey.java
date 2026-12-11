package com.kholodilin.collector.model;

import java.util.UUID;

/** Map key for process-local attempt identity ({@code origin} + {@code attemptId}). */
public record InMemoryJobAttemptKey(String origin, UUID attemptId) {}
