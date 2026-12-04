package com.kholodilin.collector.model.github;

import java.time.Instant;

/** Single release observation. */
public record ReleaseObservation(
    boolean present,
    long id,
    boolean draft,
    String tagName,
    String name,
    String htmlUrl,
    Instant publishedAt,
    Instant createdAt) {
  public static ReleaseObservation absent() {
    return new ReleaseObservation(false, 0L, false, null, null, null, null, null);
  }

  public Instant timestamp() {
    return publishedAt != null ? publishedAt : createdAt;
  }
}
