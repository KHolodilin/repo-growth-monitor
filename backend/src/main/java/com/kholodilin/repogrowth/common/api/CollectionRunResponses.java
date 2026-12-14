package com.kholodilin.repogrowth.common.api;

import java.time.Instant;
import java.util.List;

/**
 * Wire-compatible collection-run DTOs shared by collection and traffic read APIs. Kept in common so
 * traffic does not import collection and collection does not import traffic.
 */
public final class CollectionRunResponses {
  private CollectionRunResponses() {}

  public record CollectionRunResponse(
      long id,
      long repositoryId,
      String businessDate,
      String status,
      int plannedJobs,
      int successfulJobs,
      int failedJobs,
      Instant createdAt,
      Instant completedAt,
      List<CollectionJobResponse> jobs) {}

  public record CollectionJobResponse(
      long id,
      String jobType,
      String status,
      int attempt,
      String errorCode,
      String errorMessage,
      Instant startedAt,
      Instant completedAt) {}
}
