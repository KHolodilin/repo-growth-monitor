package com.kholodilin.collector.model.github;

import java.time.Instant;

/** Pull-request row for growth-event collection. */
public record PullObservation(
    long id,
    String title,
    String htmlUrl,
    Instant createdAt,
    Instant mergedAt,
    String actorLogin,
    String actorType,
    boolean merged) {}
