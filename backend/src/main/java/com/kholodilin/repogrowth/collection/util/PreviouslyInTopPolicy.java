package com.kholodilin.repogrowth.collection.util;

/**
 * Freezes {@code Parameters.previouslyInTop} for search/topic jobs (B1 / TZ §7.3).
 *
 * <ul>
 *   <li>no prior SUCCESS → {@code false} (first collect; no confirmation)
 *   <li>SUCCESS with null / out-of-limit position → {@code false}
 *   <li>SUCCESS with position inside limit → {@code true}
 * </ul>
 */
public final class PreviouslyInTopPolicy {
  private PreviouslyInTopPolicy() {}

  /**
   * @param hadSuccessfulRun whether a prior SUCCESS row exists
   * @param lastPosition tracked position from that SUCCESS (nullable)
   * @param resultLimit frozen top size for this job
   */
  public static boolean freeze(boolean hadSuccessfulRun, Integer lastPosition, int resultLimit) {
    if (!hadSuccessfulRun) {
      return false;
    }
    return lastPosition != null && lastPosition > 0 && lastPosition <= resultLimit;
  }
}
