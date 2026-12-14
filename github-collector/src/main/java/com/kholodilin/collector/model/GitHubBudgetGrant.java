package com.kholodilin.collector.model;

import java.time.Instant;
import java.util.UUID;

/** Durable cross-node GitHub budget grant. */
public record GitHubBudgetGrant(UUID permitId, Instant leasedUntil, Instant retryAt) {}
