package com.kholodilin.collector.service;

import com.kholodilin.collector.integration.delivery.ResultDeliveryTransport;
import com.kholodilin.collector.model.DeliveryError;
import com.kholodilin.collector.model.DeliveryOutcome;
import com.kholodilin.collector.model.DeliverySettings;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.util.RetryBackoff;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Only terminal immutable results are delivered; retrying transport never calls a source collector.
 * Claims one delivery, hands it to the client and decides acknowledge / retry / dead-letter from
 * the client's outcome.
 */
@Service
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.delivery.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class ResultDeliveryService {
  private final JobQueue queue;
  private final DeliverySettings settings;
  private final ResultDeliveryTransport client;
  private final Clock clock;

  public boolean poll(String owner) {
    var candidate = queue.claimDelivery(owner, settings.lease());
    if (candidate.isEmpty()) return queue.archiveDelivered();
    var delivery = candidate.get();
    log.info(
        "Delivery start owner={} jobId={} generation={} ref={}",
        owner,
        delivery.jobId(),
        delivery.generation(),
        delivery.destination());
    DeliveryOutcome outcome =
        client.deliver(delivery.origin(), delivery.destination(), delivery.payload());
    switch (outcome) {
      case DELIVERED -> {
        if (queue.acknowledge(delivery)) queue.archive(delivery.jobId(), delivery.jobGeneration());
        log.info(
            "Delivery acknowledged jobId={} generation={} ref={}",
            delivery.jobId(),
            delivery.generation(),
            delivery.destination());
      }
      case RETRYABLE -> retry(delivery);
      case REJECTED -> {
        log.error(
            "Delivery rejected jobId={} generation={} ref={} origin={}",
            delivery.jobId(),
            delivery.generation(),
            delivery.destination(),
            delivery.origin());
        queue.deadLetter(delivery, DeliveryError.REJECTED);
      }
      case DESTINATION_UNAVAILABLE -> {
        log.error(
            "Delivery destination unavailable jobId={} generation={} ref={} origin={}",
            delivery.jobId(),
            delivery.generation(),
            delivery.destination(),
            delivery.origin());
        queue.deadLetter(delivery, DeliveryError.DESTINATION_UNAVAILABLE);
      }
    }
    return true;
  }

  private void retry(JobQueue.Delivery delivery) {
    var policy = settings.retry();
    if (delivery.generation() >= policy.maxAttempts()) {
      log.error(
          "Delivery retry exhausted jobId={} generation={} ref={} origin={}",
          delivery.jobId(),
          delivery.generation(),
          delivery.destination(),
          delivery.origin());
      queue.deadLetter(delivery, DeliveryError.RETRY_EXHAUSTED);
    } else {
      Duration wait =
          RetryBackoff.delay(
              Math.max(0, (int) delivery.generation() - 1),
              policy.initialDelay(),
              policy.maxDelay(),
              policy.multiplier(),
              policy.jitter());
      log.info(
          "Delivery retry scheduled jobId={} generation={} delay={} ref={}",
          delivery.jobId(),
          delivery.generation(),
          wait,
          delivery.destination());
      queue.retryDelivery(delivery, clock.instant().plus(wait));
    }
  }
}
