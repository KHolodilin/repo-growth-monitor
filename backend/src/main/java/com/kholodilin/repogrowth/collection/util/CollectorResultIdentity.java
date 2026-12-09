package com.kholodilin.repogrowth.collection.util;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.idempotency.exception.IdempotencyConflictException;
import com.kholodilin.idempotency.model.IdempotencyKey;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.Map;
import java.util.Objects;

/** Guards collector result identity against the locked assignment. */
public final class CollectorResultIdentity {
  private CollectorResultIdentity() {}

  public static void requireAuthorized(String node, Map<String, Object> attempt) {
    if (attempt == null || !node.equals(attempt.get("node_key")))
      throw ApiException.forbidden("Result is not authorized for this assignment");
  }

  public static void requireMatching(
      JobRequest job, ResultDelivery result, Map<String, Object> attempt) {
    requireJobMatch(job, result);
    requireRepositoryMatch(job, result);
    requireCollectorJobMatch(result, attempt);
  }

  private static void requireJobMatch(JobRequest job, ResultDelivery result) {
    if (!job.jobId().equals(result.jobId()) || job.type() != result.type()) throw conflict(result);
  }

  private static void requireRepositoryMatch(JobRequest job, ResultDelivery result) {
    String expectedGithubId = job.repository() == null ? null : job.repository().githubId();
    if (!Objects.equals(expectedGithubId, result.repositoryGithubId())) throw conflict(result);
  }

  private static void requireCollectorJobMatch(ResultDelivery result, Map<String, Object> attempt) {
    if (attempt.get("collector_job_id") != null
        && !attempt.get("collector_job_id").equals(result.collectorJobId())) throw conflict(result);
  }

  public static IdempotencyConflictException conflict(ResultDelivery result) {
    return new IdempotencyConflictException(
        new IdempotencyKey("APPLY_COLLECTOR_RESULT", result.eventId().toString()),
        "retained-receipt",
        "different-result");
  }
}
