package com.kholodilin.repogrowth.common.model;

import java.time.Duration;
import java.time.LocalTime;

/**
 * Plain collection / planner settings. {@code roleEnabled} comes from {@code rgm.planner.enabled}
 * (role-level switch); {@link Planner#enabled()} is {@code collection.planner.enabled}.
 */
public record CollectionSettings(
    int workers, Duration jobLease, Planner planner, boolean roleEnabled) {
  public record Planner(
      boolean enabled,
      LocalTime from,
      LocalTime to,
      Duration interval,
      Duration snapshotInterval) {}
}
