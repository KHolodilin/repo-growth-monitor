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
    InMemoryQueuedJob job = store.findByAttempt(new InMemoryJobAttemptKey(origin, attemptId));
    return job == null ? Optional.empty() : status(job.publicId, origin);
  }

  public Map<String, Object> diagnostics(String origin) {
    Instant now = store.now();
    long pending = 0;
    long dead = 0;
    Instant oldest = null;
    for (InMemoryQueuedJob job : store.jobs()) {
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
    InMemoryQueuedJob job = store.findByPublicId(publicId);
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
    InMemoryQueuedJob job = store.findByPublicId(publicId);
    if (job == null || !origin.equals(job.origin) || job.resultPayload == null) {
      return Optional.empty();
    }
    return Optional.of(job.resultPayload);
  }

  public boolean archiveDelivered() {
    return store.locked(
        () -> {
          for (InMemoryQueuedJob job : store.jobs()) {
            if (job.deliveryState == DeliveryState.DELIVERED && job.state.isTerminal()) {
              return store.remove(job);
            }
          }
          return false;
        });
  }

  public boolean archive(long jobId, long expectedGeneration) {
    return store.locked(
        () -> {
          InMemoryQueuedJob job = store.findById(jobId);
          if (job == null || job.generation.get() != expectedGeneration) {
            return false;
          }
          if (!job.state.isTerminal() || job.deliveryState != DeliveryState.DELIVERED) {
            return false;
          }
          return store.remove(job);
        });
  }

  public Optional<Stored> find(UUID publicId) {
    InMemoryQueuedJob job = store.findByPublicId(publicId);
    if (job == null) {
      return Optional.empty();
    }
    var mapper = store.json();
    var root = mapper.createObjectNode();
    var jobNode = root.putObject("job");
    jobNode.put("id", job.id);
    jobNode.put("state", job.state.name());
    jobNode.put("generation", job.generation.get());
    if (job.resultPayload != null) {
      var result = root.putObject("result");
      result.put("public_id", job.resultId.toString());
      result.put("event_id", job.eventId.toString());
      result.set("payload", mapper.readTree(job.resultPayload));
    }
    return Optional.of(
        new Stored(
            new Accepted(job.id, job.publicId, job.state.name(), true, job.acceptedAt),
            job.archivedAt,
            mapper.writeValueAsString(root)));
  }

  public Map<String, Long> jobCountsByState() {
    Map<String, Long> counts = new LinkedHashMap<>();
    for (InMemoryQueuedJob job : store.jobs()) {
      counts.merge(job.state.name(), 1L, Long::sum);
    }
    return counts;
  }

  public long inFlight() {
    long n = 0;
    for (InMemoryQueuedJob job : store.jobs()) {
      if (job.state.isRunning() || job.deliveryState == DeliveryState.SENDING) {
        n++;
      }
    }
    return n;
  }

  public void clear() {
    store.locked(store::clear);
  }
}
