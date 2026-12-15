package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.integration.CollectorDispatchTransport;
import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import com.kholodilin.repogrowth.collection.model.DispatchSendResult;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.repository.DispatchRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Claims pending dispatches and applies transport outcomes — no RestClient / HttpStatus here. */
@Slf4j
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectorDispatcher {
  private final DispatchRepository repository;
  private final CollectorDispatchTransport transport;
  private final OrchestrationSettings settings;
  private final Clock clock;
  private final String owner = "dispatch-" + UUID.randomUUID();

  @Scheduled(fixedDelayString = "${rgm.orchestration.dispatch-interval:1000}")
  public void tick() {
    dispatchOne();
  }

  public boolean dispatchOne() {
    if (TransactionSynchronizationManager.isActualTransactionActive())
      throw new IllegalStateException("Dispatch HTTP must run outside a transaction");
    var pending = repository.claim(owner, settings.dispatchLease());
    if (pending.isEmpty()) return false;
    var claim = pending.get();
    if (!claim.deadlineAt().isAfter(clock.instant())) {
      log.info("Dispatch expired attemptId={} jobId={}", claim.attemptId(), claim.jobId());
      repository.expired(claim);
      return true;
    }
    log.info("Dispatch start attemptId={} jobId={}", claim.attemptId(), claim.jobId());
    DispatchSendResult result = transport.send(claim);
    if (result instanceof DispatchSendResult.Accepted accepted) {
      repository.acknowledge(claim, accepted);
      log.info("Dispatch accepted attemptId={} jobId={}", claim.attemptId(), claim.jobId());
    } else if (result instanceof DispatchSendResult.Failed failed) {
      boolean retry = failed.retry();
      if (retry) {
        log.warn(
            "Dispatch failed, will retry attemptId={} jobId={} error={}",
            claim.attemptId(),
            claim.jobId(),
            failed.error());
      } else {
        log.error(
            "Dispatch failed attemptId={} jobId={} error={}",
            claim.attemptId(),
            claim.jobId(),
            failed.error());
      }
      boolean preserveSendBudget =
          failed.error() == DispatchError.HTTP_RETRY && failed.retryAfter() != null;
      repository.failed(
          claim,
          failed.error(),
          failed.retry(),
          retryDelay(claim, failed.retryAfter()),
          preserveSendBudget);
    }
    return true;
  }

  /**
   * Capacity / rate-limit Retry-After dominates and must not inflate from {@code send_count}.
   * Without Retry-After, keep exponential backoff capped at 5 minutes.
   */
  Duration retryDelay(DispatchClaim claim, Duration retryAfter) {
    if (retryAfter != null) {
      return Duration.ofMillis(Math.min(300_000L, Math.max(0L, retryAfter.toMillis())));
    }
    long backoff =
        Math.min(
            300_000L,
            settings.retryDelay().toMillis()
                * (1L << Math.min(Math.max(claim.sendCount() - 1, 0), 6)));
    return Duration.ofMillis(backoff);
  }
}
