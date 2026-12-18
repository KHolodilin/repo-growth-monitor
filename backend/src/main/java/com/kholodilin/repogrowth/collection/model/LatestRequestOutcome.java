package com.kholodilin.repogrowth.collection.model;

import java.time.LocalDate;

/** Newest finished collection request for one repository, used when the legacy run is older. */
public record LatestRequestOutcome(
    long repositoryId, LocalDate businessDate, String state, String reason) {}
