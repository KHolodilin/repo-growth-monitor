package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.DeliveryError;
import com.kholodilin.collector.model.DeliveryState;
import com.kholodilin.collector.model.InMemoryQueuedJob;
import com.kholodilin.collector.repository.JobQueue.Delivery;
import com.kholodilin.collector.util.InMemoryJobSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/** Delivery claim / ack / retry / dead-letter for process-local jobs. */
@Repository
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class InMemoryJobDeliveryOps {
  private final InMemoryJobStore store;

  public Optional<Delivery> claimDelivery(String worker, Duration duration) {
    InMemoryJobSupport.owner(worker);
    long ms = InMemoryJobSupport.millis(duration);
    Instant now = store.clock.instant();
    store.lock.lock();
    try {
      InMemoryQueuedJob job = claimableDelivery(now);
      if (job == null) {
        return Optional.empty();
      }
      job.deliveryState = DeliveryState.SENDING;
      long deliveryGeneration = job.deliveryGeneration.incrementAndGet();
      job.deliveryLockedBy = worker;
      job.deliveryLockedUntil = now.plusMillis(ms);
      return Optional.of(
          new Delivery(
              job.deliveryId,
              worker,
              deliveryGeneration,
              job.destination,
              job.resultPayload,
              job.origin,
              job.id,
              job.generation.get()));
    } finally {
      store.lock.unlock();
    }
  }

  public boolean acknowledge(Delivery delivery) {
    Instant now = store.clock.instant();
    store.lock.lock();
    try {
      InMemoryQueuedJob job = store.jobs.get(delivery.jobId());
      if (!holdsDelivery(job, delivery, now)) {
        return false;
      }
      job.deliveryState = DeliveryState.DELIVERED;
      job.deliveryLockedBy = null;
      job.deliveryLockedUntil = null;
      return true;
    } finally {
      store.lock.unlock();
    }
  }

  public boolean retryDelivery(Delivery delivery, Instant nextAttempt) {
    Instant now = store.clock.instant();
    store.lock.lock();
    try {
      InMemoryQueuedJob job = store.jobs.get(delivery.jobId());
      if (!holdsDelivery(job, delivery, now)) {
        return false;
      }
      job.deliveryState = DeliveryState.RETRY;
      job.deliveryNextAttemptAt = nextAttempt;
      job.deliveryLockedBy = null;
      job.deliveryLockedUntil = null;
      return true;
    } finally {
      store.lock.unlock();
    }
  }

  public boolean deadLetter(Delivery delivery, DeliveryError error) {
    java.util.Objects.requireNonNull(error);
    Instant now = store.clock.instant();
    store.lock.lock();
    try {
      InMemoryQueuedJob job = store.jobs.get(delivery.jobId());
      if (!holdsDelivery(job, delivery, now)) {
        return false;
      }
      job.deliveryState = DeliveryState.DEAD;
      job.deliveryLockedBy = null;
      job.deliveryLockedUntil = null;
      return true;
    } finally {
      store.lock.unlock();
    }
  }

  public boolean confirmDelivery(UUID publicId, String origin, UUID eventId) {
    store.lock.lock();
    try {
      Long id = store.byPublicId.get(publicId);
      if (id == null) {
        return false;
      }
      InMemoryQueuedJob job = store.jobs.get(id);
      if (job == null
          || !origin.equals(job.origin)
          || job.eventId == null
          || !job.eventId.equals(eventId)
          || job.deliveryState == null) {
        return false;
      }
      job.deliveryState = DeliveryState.DELIVERED;
      job.deliveryLockedBy = null;
      job.deliveryLockedUntil = null;
      return true;
    } finally {
      store.lock.unlock();
    }
  }

  public boolean requeueDelivery(UUID publicId, String origin) {
    store.lock.lock();
    try {
      Long id = store.byPublicId.get(publicId);
      if (id == null) {
        return false;
      }
      InMemoryQueuedJob job = store.jobs.get(id);
      if (job == null || !origin.equals(job.origin)) {
        return false;
      }
      if (job.deliveryState == null || !job.deliveryState.isRequeueable()) {
        return false;
      }
      job.deliveryState = DeliveryState.READY;
      job.deliveryLockedBy = null;
      job.deliveryLockedUntil = null;
      job.deliveryGeneration.incrementAndGet();
      job.deliveryNextAttemptAt = Instant.EPOCH;
      return true;
    } finally {
      store.lock.unlock();
    }
  }

  private InMemoryQueuedJob claimableDelivery(Instant now) {
    InMemoryQueuedJob best = null;
    for (InMemoryQueuedJob job : store.jobs.values()) {
      if (job.deliveryState == null) {
        continue;
      }
      boolean ready = job.deliveryState.isDue() && !job.deliveryNextAttemptAt.isAfter(now);
      boolean expired =
          job.deliveryState.isSending()
              && job.deliveryLockedUntil != null
              && !job.deliveryLockedUntil.isAfter(now);
      if (!ready && !expired) {
        continue;
      }
      if (best == null
          || job.deliveryNextAttemptAt.isBefore(best.deliveryNextAttemptAt)
          || (job.deliveryNextAttemptAt.equals(best.deliveryNextAttemptAt)
              && job.deliveryId < best.deliveryId)) {
        best = job;
      }
    }
    return best;
  }

  private static boolean holdsDelivery(InMemoryQueuedJob job, Delivery d, Instant now) {
    return job != null
        && job.deliveryState != null
        && job.deliveryState.isSending()
        && d.owner().equals(job.deliveryLockedBy)
        && d.generation() == job.deliveryGeneration.get()
        && job.deliveryLockedUntil != null
        && job.deliveryLockedUntil.isAfter(now);
  }
}
