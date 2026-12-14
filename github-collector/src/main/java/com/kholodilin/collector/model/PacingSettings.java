package com.kholodilin.collector.model;

import java.time.Duration;

/** Local GitHub pacing: concurrency, per-resource intervals, and bucket-cache sizing. */
public record PacingSettings(
    int concurrency,
    Duration coreInterval,
    Duration searchInterval,
    Duration graphqlInterval,
    long bucketCacheMaximumSize,
    Duration bucketCacheExpireAfterAccess) {
  public Duration interval(String resource) {
    return switch (resource) {
      case "search" -> searchInterval;
      case "graphql" -> graphqlInterval;
      default -> coreInterval;
    };
  }
}
