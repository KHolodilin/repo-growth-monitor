package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.CapacityExceededException;
import com.kholodilin.collector.model.DeliveryState;
import com.kholodilin.collector.model.InMemoryJobQueueSettings;
import com.kholodilin.collector.model.InMemoryQueuedJob;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.model.WorkQueue;
import com.kholodilin.collector.repository.JobQueue.Lease;
import com.kholodilin.collector.util.FairClientClaim;
import com.kholodilin.collector.util.InMemoryJobSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/** Claim / renew / retry / complete for process-local jobs. */
@Repository
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class InMemoryJobLeaseOps {
  private final InMemoryJobQueueSettings settings;
  private final InMemoryJobStore store;

  /** Fairness helper is process-local state, not a Spring bean. */
  private final FairClientClaim fairClients = new FairClientClaim();

  public Optional<Lease> claim(String worker, Duration duration) {
    return claim(worker, duration, null);
  }

  public Optional<Lease> claim(String worker, Duration duration, WorkQueue queue) {
    InMemoryJobSupport.owner(worker);
    long ms = InMemoryJobSupport.millis(duration);
    Instant now = store.now();
    return store.locked(() -> {
      InMemoryQueuedJob job = claimable(now, queue);
      if (job == null) {
        return Optional.empty();
      }
      job.state = LocalJobState.RUNNING;
      long generation = job.generation.incrementAndGet();
      job.lockedBy = worker;
      job.lockedUntil = now.plusMillis(ms);
      job.nextAttemptAt = now;
      job.progressAt = now;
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
    });
  }

  public boolean renew(Lease lease, Duration duration) {
    long ms = InMemoryJobSupport.millis(duration);
    Instant now = store.now();
    return store.locked(() -> {
      InMemoryQueuedJob job = store.findById(lease.id());
      if (!holds(job, lease, now)) {
        return false;
      }
      // Heartbeat extends the lease only — it must not look like real progress (TZ §8 / U30).
      job.lockedUntil = now.plusMillis(ms);
      return true;
    });
  }

  /** Records genuine work progress (checkpoint / page / result), not a lease heartbeat. */
  public boolean markProgress(Lease lease) {
    Instant now = store.now();
    return store.locked(() -> {
      InMemoryQueuedJob job = store.findById(lease.id());
      if (!holds(job, lease, now)) {
        return false;
      }
      job.progressAt = now;
      return true;
    });
  }

  public boolean retry(Lease lease, Instant nextAttempt, boolean countFailure) {
    Instant now = store.now();
    return store.locked(() -> {
      InMemoryQueuedJob job = store.findById(lease.id());
      if (!holds(job, lease, now)) {
        return false;
      }
      job.state = LocalJobState.RETRY;
      job.lockedBy = null;
      job.lockedUntil = null;
      job.nextAttemptAt = nextAttempt;
      job.progressAt = now;
      if (countFailure) {
        job.failures.incrementAndGet();
      }
      return true;
    });
  }

  public boolean complete(
      Lease lease, LocalJobState terminalState, UUID resultId, UUID eventId, String payload) {
    java.util.Objects.requireNonNull(terminalState);
    if (!terminalState.isTerminal()) {
      throw new IllegalArgumentException("Terminal state required");
    }
    java.util.Objects.requireNonNull(resultId);
    java.util.Objects.requireNonNull(eventId);
    java.util.Objects.requireNonNull(payload);
    Instant now = store.now();
    int bytes = InMemoryJobSupport.utf8(payload);
    return store.locked(() -> {
      InMemoryQueuedJob job = store.findById(lease.id());
      if (!holds(job, lease, now)) {
        return false;
      }
      if (store.totalBytes() + bytes > settings.maxQueueBytes()) {
        throw new CapacityExceededException("Result exceeds maxQueueBytes");
      }
      job.state = terminalState;
      job.lockedBy = null;
      job.lockedUntil = null;
      job.progressAt = now;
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
      store.addBytes(bytes);
      return true;
    });
  }

  private InMemoryQueuedJob claimable(Instant now, WorkQueue queue) {
    List<InMemoryQueuedJob> ready = new ArrayList<>();
    for (InMemoryQueuedJob job : store.jobs()) {
      if (queue != null && job.queue != queue) {
        continue;
      }
      boolean due = job.state.isDue() && !job.nextAttemptAt.isAfter(now);
      boolean expired =
          job.state.isRunning() && job.lockedUntil != null && !job.lockedUntil.isAfter(now);
      if (due || expired) {
        ready.add(job);
      }
    }
    if (ready.isEmpty()) {
      return null;
    }
    String laneKey = queue == null ? "ANY" : queue.name();
    return fairClients.select(laneKey, ready);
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
