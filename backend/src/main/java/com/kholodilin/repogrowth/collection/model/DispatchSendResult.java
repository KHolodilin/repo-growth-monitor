package com.kholodilin.repogrowth.collection.model;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Outcome of one collector dispatch HTTP attempt. */
public sealed interface DispatchSendResult {
  record Accepted(UUID jobId, UUID attemptId, UUID collectorJobId, Instant acceptedAt)
      implements DispatchSendResult {}

  record Failed(DispatchError error, boolean retry, Duration retryAfter)
      implements DispatchSendResult {}
}
