package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.InMemoryJobAttemptKey;

import com.kholodilin.collector.model.AttemptConflictException;
import com.kholodilin.collector.model.CapacityExceededException;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.repository.JobQueue.Accepted;
import com.kholodilin.collector.repository.JobQueue.Submission;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/** Accepts new submissions into the process-local job maps. */
final class InMemoryJobAcceptor {
  private final int maxJobs;
  private final long maxQueueBytes;
  private final int maxRequestBytes;
  private final Clock clock;
  private final AtomicLong ids;
  private final ConcurrentHashMap<Long, InMemoryQueuedJob> jobs;
  private final ConcurrentHashMap<InMemoryJobAttemptKey, Long> byAttempt;
  private final ConcurrentHashMap<UUID, Long> byPublicId;
  private final ReentrantLock lock;
  private final AtomicLong totalBytes;

  InMemoryJobAcceptor(
      int maxJobs,
      long maxQueueBytes,
      int maxRequestBytes,
      Clock clock,
      AtomicLong ids,
      ConcurrentHashMap<Long, InMemoryQueuedJob> jobs,
      ConcurrentHashMap<InMemoryJobAttemptKey, Long> byAttempt,
      ConcurrentHashMap<UUID, Long> byPublicId,
      ReentrantLock lock,
      AtomicLong totalBytes) {
    this.maxJobs = maxJobs;
    this.maxQueueBytes = maxQueueBytes;
    this.maxRequestBytes = maxRequestBytes;
    this.clock = clock;
    this.ids = ids;
    this.jobs = jobs;
    this.byAttempt = byAttempt;
    this.byPublicId = byPublicId;
    this.lock = lock;
    this.totalBytes = totalBytes;
  }

  Accepted accept(Submission s) {
    InMemoryJobSupport.owner(s.origin());
    InMemoryJobSupport.owner(s.destination());
    java.util.Objects.requireNonNull(s.jobId());
    java.util.Objects.requireNonNull(s.attemptId());
    java.util.Objects.requireNonNull(s.payload());
    java.util.Objects.requireNonNull(s.deadline());
    int requestBytes = InMemoryJobSupport.utf8(s.payload());
    if (requestBytes > maxRequestBytes) {
      throw new CapacityExceededException("Request exceeds maxRequestBytes");
    }
    String digest = InMemoryJobSupport.hash(s.payload(), s.destination(), s.deadline());
    InMemoryJobAttemptKey key = new InMemoryJobAttemptKey(s.origin(), s.attemptId());
    lock.lock();
    try {
      Accepted replay = replay(key, digest, s.jobId());
      if (replay != null) {
        return replay;
      }
      return insert(s, key, digest, requestBytes);
    } finally {
      lock.unlock();
    }
  }

  private Accepted replay(InMemoryJobAttemptKey key, String digest, UUID jobId) {
    Long existingId = byAttempt.get(key);
    if (existingId == null) {
      return null;
    }
    InMemoryQueuedJob job = jobs.get(existingId);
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
    if (jobs.size() >= maxJobs) {
      throw new CapacityExceededException("Queue is at maxJobs");
    }
    if (totalBytes.get() + requestBytes > maxQueueBytes) {
      throw new CapacityExceededException("Queue is at maxQueueBytes");
    }
    long id = ids.incrementAndGet();
    UUID publicId = UUID.randomUUID();
    Instant acceptedAt = clock.instant();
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
    jobs.put(id, job);
    byAttempt.put(key, id);
    byPublicId.put(publicId, id);
    totalBytes.addAndGet(requestBytes);
    return new Accepted(id, publicId, LocalJobState.READY.name(), false, acceptedAt);
  }
}
