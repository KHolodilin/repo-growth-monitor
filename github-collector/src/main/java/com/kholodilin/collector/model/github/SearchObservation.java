package com.kholodilin.collector.model.github;

import java.time.Instant;
import java.util.List;

/** Search/topic ranking observation (no raw GitHub search JSON). */
public record SearchObservation(
    long totalCount,
    boolean incompleteResults,
    List<Hit> items,
    Integer trackedPosition,
    boolean allPublic) {
  public SearchObservation {
    items = items == null ? List.of() : List.copyOf(items);
  }

  public record Hit(
      String id,
      String fullName,
      String ownerLogin,
      long stars,
      long forks,
      String language,
      String description,
      String htmlUrl,
      Instant createdAt,
      Instant updatedAt,
      Instant pushedAt,
      boolean knownPublic) {}
}
