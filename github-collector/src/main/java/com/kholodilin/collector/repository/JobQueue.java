package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.DeliveryError;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.model.WorkQueue;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Local execution/outbox port. No GitHub or HTTP work runs in these mutations. */
public interface JobQueue {
  record Submission(
      String origin,
      UUID jobId,
      UUID attemptId,
      String payload,
      String destination,
      Instant deadline,
      WorkQueue queue) {
    /** Backward-compatible constructor; unclassified work lands on {@link WorkQueue#METRICS}. */
    public Submission(
        String origin,
        UUID jobId,
        UUID attemptId,
        String payload,
        String destination,
        Instant deadline) {
      this(origin, jobId, attemptId, payload, destination, deadline, WorkQueue.METRICS);
    }

    public Submission {
      Objects.requireNonNull(queue, "queue");
    }
  }

  record Accepted(long id, UUID publicId, String state, boolean replay, Instant acceptedAt) {}

  record Lease(
      long id,
      String owner,
      long generation,
      String payload,
      Instant deadline,
      String origin,
      UUID publicId,
      int failures) {}

  record Delivery(
      long id,
      String owner,
      long generation,
      String destination,
      String payload,
      String origin,
      long jobId,
      long jobGeneration) {}

  /** Process-local view of a job's lifecycle; wire mapping belongs to the service layer. */
  record Status(
      UUID publicId,
      UUID jobId,
      UUID attemptId,
      LocalJobState state,
      Instant updatedAt,
      UUID resultId,
      Instant nextAttemptAt) {
    public Status(
        UUID publicId,
        UUID jobId,
        UUID attemptId,
        LocalJobState state,
        Instant updatedAt,
        UUID resultId) {
      this(publicId, jobId, attemptId, state, updatedAt, resultId, null);
    }
  }

  record Stored(Accepted identity, Instant archivedAt, String snapshot) {}

  Accepted accept(Submission submission);

  /**
   * Claims any due job (legacy / tests). Prefer {@link #claim(String, Duration, WorkQueue)} so
   * workers stay in their lane.
   */
  Optional<Lease> claim(String owner, Duration duration);

  /** Claims the next due job that belongs to {@code queue}. */
  Optional<Lease> claim(String owner, Duration duration, WorkQueue queue);

  boolean renew(Lease lease, Duration duration);

  /**
   * Records genuine work progress. Must not be called from lease heartbeats — renew extends the
   * lease without updating progress (TZ §8 / U30).
   */
  boolean markProgress(Lease lease);

  boolean retry(Lease lease, Instant nextAttempt);

  boolean retry(Lease lease, Instant nextAttempt, boolean countFailure);

  /**
   * Persists a terminal outcome; {@code terminalState} must satisfy {@link
   * LocalJobState#isTerminal()}.
   */
  boolean complete(
      Lease lease, LocalJobState terminalState, UUID resultId, UUID eventId, String payload);

  Optional<Delivery> claimDelivery(String owner, Duration duration);

  boolean acknowledge(Delivery delivery);

  boolean retryDelivery(Delivery delivery, Instant nextAttempt);

  boolean deadLetter(Delivery delivery, DeliveryError error);

  Optional<Status> statusByAttempt(UUID attemptId, String origin);

  Map<String, Object> diagnostics(String origin);

  Optional<Status> status(UUID publicId, String origin);

  Optional<String> result(UUID publicId, String origin);

  boolean confirmDelivery(UUID publicId, String origin, UUID eventId);

  boolean requeueDelivery(UUID publicId, String origin);

  boolean archiveDelivered();

  boolean archive(long jobId, long expectedGeneration);

  Optional<Stored> find(UUID publicId);
}
