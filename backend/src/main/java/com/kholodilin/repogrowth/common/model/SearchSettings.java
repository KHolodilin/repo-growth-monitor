package com.kholodilin.repogrowth.common.model;

import java.time.Duration;

/** Plain search / activity classification settings. */
public record SearchSettings(
    int workers,
    int defaultResultLimit,
    Duration enrichmentTtl,
    int gapLookbackDays,
    Activity activity) {
  public record Activity(int activeDays, int lowActivityDays) {}
}
