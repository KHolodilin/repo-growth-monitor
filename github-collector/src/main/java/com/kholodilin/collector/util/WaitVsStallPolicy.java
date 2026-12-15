package com.kholodilin.collector.util;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Distinguishes planned WAIT from a stuck worker (TZ §8 / IT08 / U30). A lease heartbeat with a
 * future nextAttemptAt is healthy wait; heartbeat older than stalledAfter without a future wake is
 * a stall.
 */
public final class WaitVsStallPolicy {
  public enum Verdict {
    HEALTHY_WAIT,
    HEALTHY_RUNNING,
    STALLED
  }

  private WaitVsStallPolicy() {}

  public static Verdict classify(
      Instant now,
      Instant progressAt,
      Instant nextAttemptAt,
      Instant lockedUntil,
      Duration stalledAfter) {
    Objects.requireNonNull(now);
    Objects.requireNonNull(stalledAfter);
    if (nextAttemptAt != null && nextAttemptAt.isAfter(now)) {
      return Verdict.HEALTHY_WAIT;
    }
    if (lockedUntil != null && lockedUntil.isAfter(now)) {
      if (progressAt == null || !progressAt.plus(stalledAfter).isBefore(now)) {
        return Verdict.HEALTHY_RUNNING;
      }
      // Lease still held but progress is older than stalledAfter → stuck worker.
      return Verdict.STALLED;
    }
    if (progressAt != null && progressAt.plus(stalledAfter).isBefore(now)) {
      return Verdict.STALLED;
    }
    return Verdict.HEALTHY_RUNNING;
  }
}
