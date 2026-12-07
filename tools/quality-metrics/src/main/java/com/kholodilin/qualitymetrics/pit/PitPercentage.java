package com.kholodilin.qualitymetrics.pit;

/**
 * Native PIT percentage semantics matching {@code org.pitest.util.PercentageCalculator} (1.30.x):
 * round half-up, but cap below 100 while any mutant remains undetected.
 */
public final class PitPercentage {
  private PitPercentage() {}

  public static int nativeScore(long total, long detected) {
    if (total < 0 || detected < 0) {
      throw new IllegalArgumentException("negative mutation counters");
    }
    if (detected > total) {
      throw new IllegalArgumentException("detected > total");
    }
    if (total == 0) {
      return 100;
    }
    if (detected == 0) {
      return 0;
    }
    if (total == detected) {
      return 100;
    }
    return Math.min(99, Math.round((100f / total) * detected));
  }
}
