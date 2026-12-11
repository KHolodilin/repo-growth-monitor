package com.kholodilin.repogrowth.traffic.model;

import java.time.Instant;
import java.time.LocalDate;

/** Traffic's read-only view of a {@code collection_run} row; status is the stored enum name. */
public record TrafficCollectionRun(
    Long id,
    long repositoryId,
    LocalDate businessDate,
    String status,
    int plannedJobs,
    int successfulJobs,
    int failedJobs,
    Instant createdAt,
    Instant completedAt) {}
