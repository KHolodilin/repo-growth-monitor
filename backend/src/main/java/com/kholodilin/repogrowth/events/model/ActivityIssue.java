package com.kholodilin.repogrowth.events.model;

import java.time.Instant;

/** Issue observation used for growth-event detection. */
public record ActivityIssue(
    long id,
    String title,
    String state,
    String htmlUrl,
    Instant createdAt,
    ActivityActor user,
    boolean pullRequest,
    boolean goodFirstIssue) {

  public boolean pullRequestIssue() {
    return pullRequest;
  }

  public boolean hasGoodFirstIssueLabel() {
    return goodFirstIssue;
  }
}
