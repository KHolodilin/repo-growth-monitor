package com.kholodilin.collector.model.github;

import java.time.Instant;

/** Issue row for growth-event collection. */
public record IssueObservation(
    long id,
    String title,
    String state,
    String htmlUrl,
    Instant createdAt,
    String actorLogin,
    String actorType,
    boolean pullRequest,
    boolean goodFirstIssue) {}
