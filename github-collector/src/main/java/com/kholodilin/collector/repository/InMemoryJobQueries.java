package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.DeliveryState;
import com.kholodilin.collector.model.InMemoryJobAttemptKey;
import com.kholodilin.collector.model.InMemoryQueuedJob;
import com.kholodilin.collector.repository.JobQueue.Accepted;
import com.kholodilin.collector.repository.JobQueue.Status;
import com.kholodilin.collector.repository.JobQueue.Stored;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/** Status / result / archive / diagnostics for process-local jobs. */
@Repository
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class InMemoryJobQueries {
  private final InMemoryJobStore store;

  public Optional<Status> statusByAttempt(UUID attemptId, String origin) {
    Long id = store.byAttempt.get(new InMemoryJobAttemptKey(origin, attemptId));
    if (id == null) {
      return Optional.empty();
    }
    InMemoryQueuedJob job = store.jobs.get(id);
    return job == null ? Optional.empty() : status(job.publicId, origin);
  }

  public Map<String, Object> diagnostics(String origin) {
    Instant now = store.clock.instant();
    long pending = 0;
    long dead = 0;
    Instant oldest = null;
    for (InMemoryQueuedJob job : store.jobs.values()) {
      if (!origin.equals(job.origin)) {
        continue;
      }
      if (job.state.isPending()) {
        pending++;
        if (oldest == null || job.acceptedAt.isBefore(oldest)) {
          oldest = job.acceptedAt;
        }
      }
      if (job.deliveryState == DeliveryState.DEAD) {
        dead++;
      }
    }
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("pending", pending);
    values.put(
        "oldestQueueAgeSeconds",
        oldest == null ? 0L : Math.max(0L, Duration.between(oldest, now).getSeconds()));
    values.put("deadDeliveries", dead);
    return values;
  }

  public Optional<Status> status(UUID publicId, String origin) {
    Long id = store.byPublicId.get(publicId);
    if (id == null) {
      return Optional.empty();
    }
    InMemoryQueuedJob job = store.jobs.get(id);
    if (job == null || !origin.equals(job.origin)) {
      return Optional.empty();
    }
    return Optional.of(
        new Status(
            job.publicId,
            job.externalJobId,
            job.externalAttemptId,
            job.state,
            job.acceptedAt,
            job.resultId));
  }

  public Optional<String> result(UUID publicId, String origin) {
    Long id = store.byPublicId.get(publicId);
    if (id == null) {
      return Optional.empty();
    }
    InMemoryQueuedJob job = store.jobs.get(id);
    if (job == null || !origin.equals(job.origin) || job.resultPayload == null) {
      return Optional.empty();
    }
    return Optional.of(job.resultPayload);
  }

  public boolean archiveDelivered() {
    store.lock.lock();
    try {
      for (InMemoryQueuedJob job : store.jobs.values()) {
        if (job.deliveryState == DeliveryState.DELIVERED && job.state.isTerminal()) {
          return remove(job);
        }
      }
      return false;
    } finally {
      store.lock.unlock();
    }
  }

  public boolean archive(long jobId, long expectedGeneration) {
    store.lock.lock();
    try {
      InMemoryQueuedJob job = store.jobs.get(jobId);
      if (job == null || job.generation.get() != expectedGeneration) {
        return false;
      }
      if (!job.state.isTerminal() || job.deliveryState != DeliveryState.DELIVERED) {
        return false;
      }
      return remove(job);
    } finally {
      store.lock.unlock();
    }
  }

  public Optional<Stored> find(UUID publicId) {
    Long id = store.byPublicId.get(publicId);
    if (id == null) {
      return Optional.empty();
    }
    InMemoryQueuedJob job = store.jobs.get(id);
    if (job == null) {
      return Optional.empty();
    }
    var root = store.json.createObjectNode();
    var jobNode = root.putObject("job");
    jobNode.put("id", job.id);
    jobNode.put("state", job.state.name());
    jobNode.put("generation", job.generation.get());
    if (job.resultPayload != null) {
      var result = root.putObject("result");
      result.put("public_id", job.resultId.toString());
      result.put("event_id", job.eventId.toString());
      result.set("payload", store.json.readTree(job.resultPayload));
    }
    return Optional.of(
        new Stored(
            new Accepted(job.id, job.publicId, job.state.name(), true, job.acceptedAt),
            job.archivedAt,
            store.json.writeValueAsString(root)));
  }

  public Map<String, Long> jobCountsByState() {
    Map<String, Long> counts = new LinkedHashMap<>();
    for (InMemoryQueuedJob job : store.jobs.values()) {
      counts.merge(job.state.name(), 1L, Long::sum);
    }
    return counts;
  }

  public long inFlight() {
    long n = 0;
    for (InMemoryQueuedJob job : store.jobs.values()) {
      if (job.state.isRunning() || job.deliveryState == DeliveryState.SENDING) {
        n++;
      }
    }
    return n;
  }

  public void clear() {
    store.lock.lock();
    try {
      store.jobs.clear();
      store.byAttempt.clear();
      store.byPublicId.clear();
      store.totalBytes.set(0);
    } finally {
      store.lock.unlock();
    }
  }

  private boolean remove(InMemoryQueuedJob job) {
    store.jobs.remove(job.id);
    store.byAttempt.remove(new InMemoryJobAttemptKey(job.origin, job.externalAttemptId));
    store.byPublicId.remove(job.publicId);
    store.totalBytes.addAndGet(-(job.payloadBytes + job.resultBytes));
    job.archivedAt = store.clock.instant();
    return true;
  }
}
