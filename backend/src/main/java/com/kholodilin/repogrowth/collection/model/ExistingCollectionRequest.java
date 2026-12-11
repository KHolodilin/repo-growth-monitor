package com.kholodilin.repogrowth.collection.model;

import java.time.LocalDate;
import java.util.UUID;

/** Existing repository collection request considered for coalescing. */
public record ExistingCollectionRequest(
    long id, UUID publicId, LocalDate businessDate, String state, String triggerKey) {
  public boolean isActive() {
    return "ACTIVE".equals(state);
  }

  public boolean matchesTrigger(String candidateTriggerKey) {
    return candidateTriggerKey != null && candidateTriggerKey.equals(triggerKey);
  }
}
