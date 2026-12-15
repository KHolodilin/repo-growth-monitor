package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.AttemptConflictException;
import com.kholodilin.collector.model.CapacityExceededException;
import com.kholodilin.collector.model.InMemoryJobAttemptKey;
import com.kholodilin.collector.model.InMemoryJobQueueSettings;
import com.kholodilin.collector.model.InMemoryQueuedJob;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.repository.JobQueue.Accepted;
import com.kholodilin.collector.repository.JobQueue.Submission;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared mutable process-local state for the in-memory job queue. Ops collaborators share this
 * holder instead of taking a long parameter list of maps and counters.
 */
@Slf4j
@Repository
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class InMemoryJobStore {
  private final ConcurrentHashMap<Long, InMemoryQueuedJob> jobs = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<InMemoryJobAttemptKey, Long> byAttempt =
      new ConcurrentHashMap<>();
  private final ConcurrentHashMap<UUID, Long> byPublicId = new ConcurrentHashMap<>();
  private final AtomicLong ids = new AtomicLong();
  private final AtomicLong totalBytes = new AtomicLong();
  private final ReentrantLock lock = new ReentrantLock();
  private final Clock clock;
  private final JsonMapper json;

  public Instant now() {
    return clock.instant();
  }

  public <T> T locked(Supplier<T> action) {
    lock.lock();
    try {
      return action.get();
    } finally {
      lock.unlock();
    }
  }

  public void locked(Runnable action) {
    lock.lock();
    try {
      action.run();
    } finally {
      lock.unlock();
    }
  }

  public int jobCount() {
    return jobs.size();
  }

  public long totalBytes() {
    return totalBytes.get();
  }

  public void addBytes(long delta) {
    totalBytes.addAndGet(delta);
  }

  public InMemoryQueuedJob findById(long id) {
    return jobs.get(id);
  }

  public InMemoryQueuedJob findByAttempt(InMemoryJobAttemptKey key) {
    Long id = byAttempt.get(key);
    return id == null ? null : jobs.get(id);
  }

  public InMemoryQueuedJob findByPublicId(UUID publicId) {
    Long id = byPublicId.get(publicId);
    return id == null ? null : jobs.get(id);
  }

  /**
   * Returns a replay {@link Accepted} when the attempt is already indexed; {@code null} when
   * absent. Throws on digest/jobId conflict or a dangling attempt index.
   */
  public Accepted replayIfPresent(InMemoryJobAttemptKey key, String digest, UUID jobId) {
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

  /** Capacity-checked insert of a READY job; indexes attempt and public id. */
  public Accepted insertReady(
      Submission s,
      InMemoryJobAttemptKey key,
      String digest,
      int requestBytes,
      InMemoryJobQueueSettings settings) {
    if (jobs.size() >= settings.maxJobs()) {
      log.warn(
          "Insert denied: maxJobs capacity jobs={} maxJobs={} origin={} attemptId={}",
          jobs.size(),
          settings.maxJobs(),
          s.origin(),
          s.attemptId());
      throw new CapacityExceededException("Queue is at maxJobs");
    }
    if (totalBytes.get() + requestBytes > settings.maxQueueBytes()) {
      log.warn(
          "Insert denied: maxQueueBytes capacity bytes={} requestBytes={} maxQueueBytes={} origin={} attemptId={}",
          totalBytes.get(),
          requestBytes,
          settings.maxQueueBytes(),
          s.origin(),
          s.attemptId());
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
            requestBytes,
            s.queue());
    jobs.put(id, job);
    byAttempt.put(key, id);
    byPublicId.put(publicId, id);
    totalBytes.addAndGet(requestBytes);
    return new Accepted(id, publicId, LocalJobState.READY.name(), false, acceptedAt);
  }

  /** Unmodifiable live view of queued jobs for iteration under {@link #locked}. */
  public Collection<InMemoryQueuedJob> jobs() {
    return Collections.unmodifiableCollection(jobs.values());
  }

  /** Unindexes the job, adjusts byte occupancy, and stamps {@code archivedAt}. */
  public boolean remove(InMemoryQueuedJob job) {
    jobs.remove(job.id);
    byAttempt.remove(new InMemoryJobAttemptKey(job.origin, job.externalAttemptId));
    byPublicId.remove(job.publicId);
    totalBytes.addAndGet(-(job.payloadBytes + job.resultBytes));
    job.archivedAt = clock.instant();
    return true;
  }

  public void clear() {
    jobs.clear();
    byAttempt.clear();
    byPublicId.clear();
    totalBytes.set(0);
  }

  /** Jackson mapper for {@link InMemoryJobQueries#find} snapshot serialization. */
  public JsonMapper json() {
    return json;
  }
}
