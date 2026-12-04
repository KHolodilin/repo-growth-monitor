package com.kholodilin.repogrowth.events.model;

import java.time.Instant;

/** Release observation used for growth-event detection. */
public record ActivityRelease(
    long id,
    Boolean draft,
    String tagName,
    String name,
    String htmlUrl,
    Instant publishedAt,
    Instant createdAt) {

  public Instant timestamp() {
    return publishedAt != null ? publishedAt : createdAt;
  }

  public String displayName() {
    if (name != null && !name.isBlank()) {
      return name;
    }
    return tagName == null || tagName.isBlank() ? "Release" : tagName;
  }
}
