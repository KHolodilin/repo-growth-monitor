package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.CapacityExceededException;
import com.kholodilin.collector.model.DeliveryState;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.repository.JobQueue.Lease;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/** Claim / renew / retry / complete for process-local jobs. */
final class InMemoryJobLeaseOps {
  private final long maxQueueBytes;
  private final Clock clock;
  private final ConcurrentHashMap<Long, InMemoryQueuedJob> jobs;
  private final ReentrantLock lock;
  private final AtomicLong totalBytes;

  InMemoryJobLeaseOps(
      long maxQueueBytes,
      Clock clock,
      ConcurrentHashMap<Long, InMemoryQueuedJob> jobs,
      ReentrantLock lock,
      AtomicLong totalBytes) {
    this.maxQueueBytes = maxQueueBytes;
    this.clock = clock;
    this.jobs = jobs;
    this.lock = lock;
    this.totalBytes = totalBytes;
  }

  Optional<Lease> claim(String worker, Duration duration) {
    InMemoryJobSupport.owner(worker);
    long ms = InMemoryJobSupport.millis(duration);
    Instant now = clock.instant();
    lock.lock();
    try {
      InMemoryQueuedJob job = claimable(now);
      if (job == null) {
        return Optional.empty();
      }
      job.state = LocalJobState.RUNNING;
      long generation = job.generation.incrementAndGet();
      job.lockedBy = worker;
      job.lockedUntil = now.plusMillis(ms);
      job.nextAttemptAt = now;
      return Optional.of(
          new Lease(
              job.id,
              worker,
              generation,
              job.payload,
              job.deadline,
              job.origin,
              job.publicId,
              job.failures.get()));
    } finally {
      lock.unlock();
    }
  }

  boolean renew(Lease lease, Duration duration) {
    long ms = InMemoryJobSupport.millis(duration);
    Instant now = clock.instant();
    lock.lock();
    try {
      InMemoryQueuedJob job = jobs.get(lease.id());
      if (!holds(job, lease, now)) {
        return false;
      }
      job.lockedUntil = now.plusMillis(ms);
      return true;
    } finally {
      lock.unlock();
    }
  }

  boolean retry(Lease lease, Instant nextAttempt, boolean countFailure) {
    Instant now = clock.instant();
    lock.lock();
    try {
      InMemoryQueuedJob job = jobs.get(lease.id());
      if (!holds(job, lease, now)) {
        return false;
      }
      job.state = LocalJobState.RETRY;
      job.lockedBy = null;
      job.lockedUntil = null;
      job.nextAttemptAt = nextAttempt;
      if (countFailure) {
        job.failures.incrementAndGet();
      }
      return true;
    } finally {
      lock.unlock();
    }
  }

  boolean complete(
      Lease lease, LocalJobState terminalState, UUID resultId, UUID eventId, String payload) {
    java.util.Objects.requireNonNull(terminalState);
    if (!terminalState.isTerminal()) {
      throw new IllegalArgumentException("Terminal state required");
    }
    java.util.Objects.requireNonNull(resultId);
    java.util.Objects.requireNonNull(eventId);
    java.util.Objects.requireNonNull(payload);
    Instant now = clock.instant();
    int bytes = InMemoryJobSupport.utf8(payload);
    lock.lock();
    try {
      InMemoryQueuedJob job = jobs.get(lease.id());
      if (!holds(job, lease, now)) {
        return false;
      }
      if (totalBytes.get() + bytes > maxQueueBytes) {
        throw new CapacityExceededException("Result exceeds maxQueueBytes");
      }
      job.state = terminalState;
      job.lockedBy = null;
      job.lockedUntil = null;
      job.resultId = resultId;
      job.eventId = eventId;
      job.resultPayload = payload;
      job.resultBytes = bytes;
      job.deliveryId = job.id;
      job.deliveryState = DeliveryState.READY;
      job.deliveryGeneration.set(0);
      job.deliveryNextAttemptAt = Instant.EPOCH;
      job.deliveryLockedBy = null;
      job.deliveryLockedUntil = null;
      totalBytes.addAndGet(bytes);
      return true;
    } finally {
      lock.unlock();
    }
  }

  private InMemoryQueuedJob claimable(Instant now) {
    InMemoryQueuedJob best = null;
    for (InMemoryQueuedJob job : jobs.values()) {
      boolean ready = job.state.isDue() && !job.nextAttemptAt.isAfter(now);
      boolean expired =
          job.state.isRunning() && job.lockedUntil != null && !job.lockedUntil.isAfter(now);
      if (!ready && !expired) {
        continue;
      }
      if (best == null
          || job.nextAttemptAt.isBefore(best.nextAttemptAt)
          || (job.nextAttemptAt.equals(best.nextAttemptAt) && job.id < best.id)) {
        best = job;
      }
    }
    return best;
  }

  private static boolean holds(InMemoryQueuedJob job, Lease lease, Instant now) {
    return job != null
        && job.state.isRunning()
        && lease.owner().equals(job.lockedBy)
        && lease.generation() == job.generation.get()
        && job.lockedUntil != null
        && job.lockedUntil.isAfter(now);
  }
}
