package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.DeliveryError;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.model.WorkQueue;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/** Process-local JobQueue. No archive partitions; delivered terminals may be dropped. */
@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
public final class InMemoryJobQueue implements JobQueue {
  private final InMemoryJobStore store;
  private final InMemoryJobAcceptor acceptor;
  private final InMemoryJobLeaseOps leases;
  private final InMemoryJobDeliveryOps deliveries;
  private final InMemoryJobQueries queries;

  @Override
  public Accepted accept(Submission s) {
    return acceptor.accept(s);
  }

  @Override
  public Optional<Lease> claim(String worker, Duration duration) {
    return leases.claim(worker, duration);
  }

  @Override
  public Optional<Lease> claim(String worker, Duration duration, WorkQueue queue) {
    return leases.claim(worker, duration, queue);
  }

  @Override
  public boolean renew(Lease lease, Duration duration) {
    return leases.renew(lease, duration);
  }

  @Override
  public boolean markProgress(Lease lease) {
    return leases.markProgress(lease);
  }

  @Override
  public boolean retry(Lease lease, Instant nextAttempt) {
    return leases.retry(lease, nextAttempt, true);
  }

  @Override
  public boolean retry(Lease lease, Instant nextAttempt, boolean countFailure) {
    return leases.retry(lease, nextAttempt, countFailure);
  }

  @Override
  public boolean complete(
      Lease lease, LocalJobState terminalState, UUID resultId, UUID eventId, String payload) {
    return leases.complete(lease, terminalState, resultId, eventId, payload);
  }

  @Override
  public Optional<Delivery> claimDelivery(String worker, Duration duration) {
    return deliveries.claimDelivery(worker, duration);
  }

  @Override
  public boolean acknowledge(Delivery delivery) {
    return deliveries.acknowledge(delivery);
  }

  @Override
  public boolean retryDelivery(Delivery delivery, Instant nextAttempt) {
    return deliveries.retryDelivery(delivery, nextAttempt);
  }

  @Override
  public boolean deadLetter(Delivery delivery, DeliveryError error) {
    return deliveries.deadLetter(delivery, error);
  }

  @Override
  public Optional<Status> statusByAttempt(UUID attemptId, String origin) {
    return queries.statusByAttempt(attemptId, origin);
  }

  @Override
  public Map<String, Object> diagnostics(String origin) {
    return queries.diagnostics(origin);
  }

  @Override
  public Optional<Status> status(UUID publicId, String origin) {
    return queries.status(publicId, origin);
  }

  @Override
  public Optional<String> result(UUID publicId, String origin) {
    return queries.result(publicId, origin);
  }

  @Override
  public boolean confirmDelivery(UUID publicId, String origin, UUID eventId) {
    return deliveries.confirmDelivery(publicId, origin, eventId);
  }

  @Override
  public boolean requeueDelivery(UUID publicId, String origin) {
    return deliveries.requeueDelivery(publicId, origin);
  }

  @Override
  public boolean archiveDelivered() {
    return queries.archiveDelivered();
  }

  @Override
  public boolean archive(long jobId, long expectedGeneration) {
    return queries.archive(jobId, expectedGeneration);
  }

  @Override
  public Optional<Stored> find(UUID publicId) {
    return queries.find(publicId);
  }

  /** Approximate job counts keyed by state name (READY/RUNNING/…). */
  public Map<String, Long> jobCountsByState() {
    return queries.jobCountsByState();
  }

  public long totalBytes() {
    return store.totalBytes();
  }

  public long inFlight() {
    return queries.inFlight();
  }

  public int size() {
    return store.jobCount();
  }

  /** Test/helper hook to drop all process-local state. */
  public void clear() {
    queries.clear();
  }
}
