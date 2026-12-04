package com.kholodilin.collector.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.logging.CollectorMdc;
import com.kholodilin.collector.model.AcceptanceSettings;
import com.kholodilin.collector.model.CapacityExceededException;
import com.kholodilin.collector.repository.InMemoryPersistenceStore;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.repository.ScopedIdempotency;
import com.kholodilin.idempotency.*;
import com.kholodilin.idempotency.model.IdempotencyKey;
import com.kholodilin.idempotency.spi.PersistenceStore;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
public class CollectorAcceptanceService {
  private static final String OPERATION = "ACCEPT_COLLECTOR_JOB";

  private final @Qualifier("collectorIdempotency") IdempotencyService idempotency;
  private final @Qualifier("collectorIdempotencyStore") PersistenceStore idempotencyStore;
  private final JobQueue queue;
  private final AcceptanceSettings acceptance;
  private final CollectorLifecycleGate gate;
  private final JsonMapper json;

  /** Origin is resolved from authenticated service identity, never a request field. */
  public JobAccepted accept(String trustedOrigin, String key, JobRequest request) {
    if (!gate.accepting()) {
      throw new CapacityExceededException("Collector is shutting down");
    }
    String scoped = ScopedIdempotency.key(trustedOrigin, key);
    if (!acceptance.destinationRefs().contains(request.destinationRef())) {
      throw new IllegalArgumentException("Unknown result destination");
    }
    CollectorMdc.bindJob(
        request.jobId() == null ? null : request.jobId().toString(),
        request.type() == null ? null : request.type().name());
    try {
      return idempotency
          .operation(OPERATION)
          .key(scoped)
          .request(request)
          .execute(
              JobAccepted.class,
              () -> {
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
              })
          .valueOrThrow();
    } catch (RuntimeException | Error failure) {
      if (idempotencyStore instanceof InMemoryPersistenceStore memory) {
        memory.rollback(new IdempotencyKey(OPERATION, scoped));
      }
      throw failure;
    }
  }
}
