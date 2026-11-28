package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.integration.CollectorTransport;
import com.kholodilin.repogrowth.collection.integration.CollectorTransport.SendResult;
import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.repository.DispatchRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Claims pending dispatches and applies transport outcomes — no RestClient / HttpStatus here. */
@Component
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectorDispatcher {
  private final DispatchRepository repository;
  private final CollectorTransport transport;
  private final OrchestrationSettings settings;
  private final Clock clock;
  private final String owner = "dispatch-" + UUID.randomUUID();

  public CollectorDispatcher(
      DispatchRepository repository,
      CollectorTransport transport,
      OrchestrationSettings settings,
      Clock clock) {
    this.repository = repository;
    this.transport = transport;
    this.settings = settings;
    this.clock = clock;
  }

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
      repository.expired(claim);
      return true;
    }
    SendResult result = transport.send(claim);
    if (result instanceof SendResult.Accepted accepted) {
      repository.acknowledge(claim, accepted.accepted());
    } else if (result instanceof SendResult.Failed failed) {
      repository.failed(claim, failed.error(), failed.retry(), retryDelay(claim, failed.retryAfter()));
    }
    return true;
  }

  /** Exponential backoff capped at 5 minutes; optional Retry-After may only raise the delay. */
  Duration retryDelay(DispatchClaim claim, Duration retryAfter) {
    long backoff =
        Math.min(
            300_000L,
            settings.retryDelay().toMillis() * (1L << Math.min(claim.sendCount() - 1, 6)));
    long delay =
        retryAfter == null
            ? backoff
            : Math.min(300_000L, Math.max(backoff, retryAfter.toMillis()));
    return Duration.ofMillis(delay);
  }
}
