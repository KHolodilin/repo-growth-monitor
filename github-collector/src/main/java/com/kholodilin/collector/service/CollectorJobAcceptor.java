package com.kholodilin.collector.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.JobAccepted;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.idempotency.ExecutionResult;
import tools.jackson.databind.json.JsonMapper;

/** Builds the accepted-job result for one idempotent acceptance attempt. */
final class CollectorJobAcceptor {
  private final JobQueue queue;
  private final JsonMapper json;

  CollectorJobAcceptor(JobQueue queue, JsonMapper json) {
    this.queue = queue;
    this.json = json;
  }

  ExecutionResult<JobAccepted> accept(String trustedOrigin, String key, JobRequest request) {
    if (!request.attemptId().toString().equals(key)) {
      throw new IllegalArgumentException("Idempotency-Key must equal attemptId");
    }
    var accepted =
        queue.accept(
            new JobQueue.Submission(
                trustedOrigin,
                request.jobId(),
                request.attemptId(),
                json.writeValueAsString(request),
                request.destinationRef(),
                request.deadlineAt()));
    return ExecutionResult.success(
        new JobAccepted(
            CollectorProtocol.VERSION,
            accepted.publicId(),
            request.jobId(),
            request.attemptId(),
            JobState.ACCEPTED,
            accepted.acceptedAt()));
  }
}
