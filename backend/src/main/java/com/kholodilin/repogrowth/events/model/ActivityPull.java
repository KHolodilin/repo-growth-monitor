package com.kholodilin.repogrowth.events.model;

import java.time.Instant;

/** Pull-request observation used for growth-event detection. */
public record ActivityPull(
    long id,
    String title,
    String htmlUrl,
    Instant createdAt,
    Instant mergedAt,
    ActivityActor user,
    boolean merged) {

  public boolean mergedPull() {
    return merged || mergedAt != null;
  }
}
