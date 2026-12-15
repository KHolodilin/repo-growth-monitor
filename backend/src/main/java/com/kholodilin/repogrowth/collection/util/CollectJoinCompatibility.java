package com.kholodilin.repogrowth.collection.util;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Whether a new Collect may join an in-flight ACTIVE request (TZ §7 / U28). Same business date may
 * coalesce; a new date must start fresh work. Configuration revision is reserved for task-level
 * checks when exposed on the request row.
 */
public final class CollectJoinCompatibility {
  public record Key(LocalDate businessDate, long configurationRevision) {
    public Key {
      Objects.requireNonNull(businessDate);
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
        && live.configurationRevision() == incoming.configurationRevision();
  }

  /** Pure join of an idle ACTIVE shell — same calendar business date only. */
  public static boolean mayJoinRequest(LocalDate liveBusinessDate, LocalDate incomingBusinessDate) {
    Objects.requireNonNull(liveBusinessDate);
    Objects.requireNonNull(incomingBusinessDate);
    return liveBusinessDate.equals(incomingBusinessDate);
  }
}
