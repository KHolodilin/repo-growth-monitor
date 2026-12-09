package com.kholodilin.collector.service;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.logging.CollectorMdc;
import com.kholodilin.collector.repository.InMemoryPersistenceStore;
import com.kholodilin.collector.util.ScopedIdempotency;
import com.kholodilin.idempotency.*;
import com.kholodilin.idempotency.model.IdempotencyKey;
import com.kholodilin.idempotency.spi.PersistenceStore;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
public class CollectorAcceptanceService {
  private static final String OPERATION = "ACCEPT_COLLECTOR_JOB";

  private final @Qualifier("collectorIdempotency") IdempotencyService idempotency;
  private final @Qualifier("collectorIdempotencyStore") PersistenceStore idempotencyStore;
  private final CollectorAcceptanceGuard acceptanceGuard;
  private final CollectorJobAcceptor jobAcceptor;

  /** Origin is resolved from authenticated service identity, never a request field. */
  public JobAccepted accept(String trustedOrigin, String key, JobRequest request) {
    acceptanceGuard.validate(request);
    String scoped = ScopedIdempotency.key(trustedOrigin, key);
    CollectorMdc.bindJob(
        request.jobId() == null ? null : request.jobId().toString(),
        request.type() == null ? null : request.type().name());
    log.info(
        "Accept start origin={} type={} jobId={} attemptId={}",
        trustedOrigin,
        request.type(),
        request.jobId(),
        request.attemptId());
    try {
      JobAccepted accepted =
          Objects.requireNonNull(
              idempotency
                  .operation(OPERATION)
                  .key(scoped)
                  .request(request)
                  .execute(JobAccepted.class, () -> jobAcceptor.accept(trustedOrigin, key, request))
                  .valueOrThrow(),
              "accept result");
      log.info(
          "Accept complete origin={} collectorJobId={} jobId={} attemptId={}",
          trustedOrigin,
          accepted.collectorJobId(),
          accepted.jobId(),
          accepted.attemptId());
      return accepted;
    } catch (RuntimeException | Error failure) {
      log.error(
          "Accept failed origin={} type={} jobId={} attemptId={}",
          trustedOrigin,
          request.type(),
          request.jobId(),
          request.attemptId(),
          failure);
      rollback(scoped);
      throw failure;
    }
  }

  private void rollback(String scoped) {
    if (idempotencyStore instanceof InMemoryPersistenceStore memory) {
      memory.rollback(new IdempotencyKey(OPERATION, scoped));
    }
  }
}
