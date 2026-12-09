package com.kholodilin.repogrowth.collection.integration;

import com.kholodilin.collector.contracts.CollectorProtocol.JobAccepted;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import java.time.Duration;

/** Outcome of one collector dispatch HTTP attempt. */
public sealed interface DispatchSendResult {
  record Accepted(JobAccepted accepted) implements DispatchSendResult {}

  record Failed(DispatchError error, boolean retry, Duration retryAfter)
      implements DispatchSendResult {}
}
