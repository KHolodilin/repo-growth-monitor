package com.kholodilin.repogrowth.common.model;

/**
 * Frozen prior SUCCESS rank observation for search/topic planning (B1).
 *
 * @param hadSuccessfulRun whether a SUCCESS row exists
 * @param position tracked position from that SUCCESS (null = known absence)
 */
public record PriorTrackedRank(boolean hadSuccessfulRun, Integer position) {
  public static PriorTrackedRank none() {
    return new PriorTrackedRank(false, null);
  }

  public static PriorTrackedRank of(Integer position) {
    return new PriorTrackedRank(true, position);
  }
}
