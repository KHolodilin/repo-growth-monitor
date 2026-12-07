package com.kholodilin.qualitymetrics.model;

import java.util.Locale;

/** Fixed status vocabulary for versioned quality JSON (§19). */
public enum MetricStatus {
  MEASURED,
  NO_ELEMENTS,
  NO_MUTANTS,
  ADDED,
  REMOVED,
  UNSUPPORTED,
  NOT_RUN,
  ERROR,
  INCOMPARABLE;

  public String wire() {
    return name().toLowerCase(Locale.ROOT);
  }

  public static MetricStatus fromWire(String value) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("status required");
    }
    return MetricStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
  }
}
