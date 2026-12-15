package com.kholodilin.collector.util;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Whether a new Collect may join an in-flight shared observation (TZ §7 / U28). Same business date
 * + configuration revision may coalesce; a new date or revision must start fresh work.
 */
public final class CollectJoinCompatibility {
  public record Key(LocalDate businessDate, long configurationRevision, String observationKey) {
    public Key {
      Objects.requireNonNull(businessDate);
      Objects.requireNonNull(observationKey);
      if (configurationRevision < 0) {
        throw new IllegalArgumentException("configurationRevision must not be negative");
      }
    }
  }

  private CollectJoinCompatibility() {}

  public static boolean mayJoin(Key live, Key incoming) {
    Objects.requireNonNull(live);
    Objects.requireNonNull(incoming);
    return live.businessDate().equals(incoming.businessDate())
        && live.configurationRevision() == incoming.configurationRevision()
        && live.observationKey().equals(incoming.observationKey());
  }
}
