package com.kholodilin.repogrowth.collection.model;

import java.time.Instant;

/** Typed shared GitHub budget row (no JDBC types). */
public record BudgetRow(
    String identityKey,
    String resource,
    long remaining,
    Instant resetAt,
    Instant nextRequestAt,
    Instant cooldownUntil) {}
