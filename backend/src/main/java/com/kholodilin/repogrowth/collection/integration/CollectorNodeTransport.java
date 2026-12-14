package com.kholodilin.repogrowth.collection.integration;

import com.kholodilin.collector.contracts.CollectorProtocol.JobStatus;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import java.util.Optional;
import java.util.UUID;

/** Outbound transport for collector node status, results, and delivery acknowledgement. */
public interface CollectorNodeTransport {
  boolean ready(String node, String endpoint);

  Optional<JobStatus> status(String node, String endpoint, UUID collectorJobId, UUID attemptId);

  Optional<ResultDelivery> result(String node, String endpoint, UUID id);

  void confirm(String node, String endpoint, UUID id, UUID eventId);
}
