package com.kholodilin.repogrowth.traffic.model;

import java.util.Locale;

public enum SnapshotKind {
  REFERRERS,
  PATHS;

  /** Blank input defaults to referrers; unknown values return null. */
  public static SnapshotKind parseOrNull(String raw) {
    if (raw == null || raw.isBlank()) {
      return REFERRERS;
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (SnapshotKind kind : values()) {
      if (kind.name().equals(normalized)) {
        return kind;
      }
    }
    return null;
  }
}
