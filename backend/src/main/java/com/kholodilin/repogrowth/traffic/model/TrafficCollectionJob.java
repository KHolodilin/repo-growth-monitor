package com.kholodilin.repogrowth.traffic.model;

import java.time.Instant;

/** Traffic's read-only view of a {@code collection_job} row; job type is the stored enum name. */
public record TrafficCollectionJob(
    Long id,
    long collectionRunId,
    long repositoryId,
    String jobType,
    TrafficCollectionJobStatus status,
    int attempt,
    Instant startedAt,
    Instant completedAt,
    String errorCode,
    String errorMessage) {

  public static final String TRAFFIC = "TRAFFIC";

  public boolean traffic() {
    return TRAFFIC.equals(jobType);
  }
}
