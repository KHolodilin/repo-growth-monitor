package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.AttemptConflictException;
import com.kholodilin.collector.model.CapacityExceededException;
import com.kholodilin.collector.model.InMemoryJobAttemptKey;
import com.kholodilin.collector.model.InMemoryJobQueueSettings;
import com.kholodilin.collector.model.InMemoryQueuedJob;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.repository.JobQueue.Accepted;
import com.kholodilin.collector.repository.JobQueue.Submission;
import com.kholodilin.collector.util.InMemoryJobSupport;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/** Accepts new submissions into the process-local job maps. */
@Repository
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class InMemoryJobAcceptor {
  private final InMemoryJobQueueSettings settings;
  private final InMemoryJobStore store;

  public Accepted accept(Submission s) {
    InMemoryJobSupport.owner(s.origin());
    InMemoryJobSupport.owner(s.destination());
    java.util.Objects.requireNonNull(s.jobId());
    java.util.Objects.requireNonNull(s.attemptId());
    java.util.Objects.requireNonNull(s.payload());
    java.util.Objects.requireNonNull(s.deadline());
    int requestBytes = InMemoryJobSupport.utf8(s.payload());
    if (requestBytes > settings.maxRequestBytes()) {
      throw new CapacityExceededException("Request exceeds maxRequestBytes");
    }
    String digest = InMemoryJobSupport.hash(s.payload(), s.destination(), s.deadline());
    InMemoryJobAttemptKey key = new InMemoryJobAttemptKey(s.origin(), s.attemptId());
    store.lock.lock();
    try {
      Accepted replay = replay(key, digest, s.jobId());
      if (replay != null) {
        return replay;
      }
      return insert(s, key, digest, requestBytes);
    } finally {
      store.lock.unlock();
    }
  }

  private Accepted replay(InMemoryJobAttemptKey key, String digest, UUID jobId) {
    Long existingId = store.byAttempt.get(key);
    if (existingId == null) {
      return null;
    }
    InMemoryQueuedJob job = store.jobs.get(existingId);
    if (job == null) {
      throw new IllegalStateException("Missing job for attempt identity");
    }
    if (!digest.equals(job.payloadHash) || !jobId.equals(job.externalJobId)) {
      throw new AttemptConflictException();
    }
    return new Accepted(job.id, job.publicId, job.state.name(), true, job.acceptedAt);
  }

  private Accepted insert(
      Submission s, InMemoryJobAttemptKey key, String digest, int requestBytes) {
    if (store.jobs.size() >= settings.maxJobs()) {
      throw new CapacityExceededException("Queue is at maxJobs");
    }
    if (store.totalBytes.get() + requestBytes > settings.maxQueueBytes()) {
      throw new CapacityExceededException("Queue is at maxQueueBytes");
    }
    long id = store.ids.incrementAndGet();
    UUID publicId = UUID.randomUUID();
    Instant acceptedAt = store.clock.instant();
    InMemoryQueuedJob job =
        new InMemoryQueuedJob(
            id,
            publicId,
            s.origin(),
            s.jobId(),
            s.attemptId(),
            digest,
            s.payload(),
            s.destination(),
            s.deadline(),
            acceptedAt,
            requestBytes);
    store.jobs.put(id, job);
    store.byAttempt.put(key, id);
    store.byPublicId.put(publicId, id);
    store.totalBytes.addAndGet(requestBytes);
    return new Accepted(id, publicId, LocalJobState.READY.name(), false, acceptedAt);
  }
}
