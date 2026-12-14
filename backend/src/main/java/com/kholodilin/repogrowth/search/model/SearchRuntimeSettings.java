package com.kholodilin.repogrowth.search.model;

import java.time.Duration;

/** Search-owned runtime settings for queries and enrichment. */
public record SearchRuntimeSettings(
    int workers, int defaultResultLimit, Duration enrichmentTtl, int gapLookbackDays) {}
