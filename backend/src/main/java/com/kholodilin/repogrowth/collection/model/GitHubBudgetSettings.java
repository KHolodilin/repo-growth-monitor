package com.kholodilin.repogrowth.collection.model;

import java.time.Duration;

/** Plain, already validated shared GitHub budget settings. */
public record GitHubBudgetSettings(
    long coreHourly,
    long searchPerMinute,
    long coreReserve,
    long searchReserve,
    Duration permitLease) {}
