package com.kholodilin.collector.model;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Mutable process-local job row held by the in-memory job queue. */
public final class InMemoryQueuedJob {
  public final long id;
  public final UUID publicId;
  public final String origin;
  public final UUID externalJobId;
  public final UUID externalAttemptId;
  public final String payloadHash;
  public final String payload;
  public final String destination;
  public final Instant deadline;
  public final Instant acceptedAt;

  /** Execution lane assigned at accept time. */
  public final WorkQueue queue;

  /** Last progress / lease activity; exposed as status {@code updatedAt}. */
  public volatile Instant progressAt;

  public volatile LocalJobState state;

  /** Claim generation; AtomicLong avoids VO_VOLATILE_INCREMENT under concurrent readers. */
  public final AtomicLong generation = new AtomicLong();

  /** Failure count for retries. */
  public final AtomicInteger failures = new AtomicInteger();

  public volatile String lockedBy;
  public volatile Instant lockedUntil;
  public volatile Instant nextAttemptAt;
  public volatile UUID resultId;
  public volatile UUID eventId;
  public volatile String resultPayload;
  public volatile int resultBytes;
  public volatile long deliveryId;
  public volatile DeliveryState deliveryState;

  /** Delivery claim generation. */
  public final AtomicLong deliveryGeneration = new AtomicLong();

  public volatile String deliveryLockedBy;
  public volatile Instant deliveryLockedUntil;
  public volatile Instant deliveryNextAttemptAt;
  public volatile Instant archivedAt;
  public volatile int payloadBytes;

  public InMemoryQueuedJob(
      long id,
      UUID publicId,
      String origin,
      UUID jobId,
      UUID attemptId,
      String hash,
      String payload,
      String destination,
      Instant deadline,
      Instant acceptedAt,
      int payloadBytes) {
    this(
        id,
        publicId,
        origin,
        jobId,
        attemptId,
        hash,
        payload,
        destination,
        deadline,
        acceptedAt,
        payloadBytes,
        WorkQueue.METRICS);
  }

  public InMemoryQueuedJob(
      long id,
      UUID publicId,
      String origin,
      UUID jobId,
      UUID attemptId,
      String hash,
      String payload,
      String destination,
      Instant deadline,
      Instant acceptedAt,
      int payloadBytes,
      WorkQueue queue) {
    this.id = id;
    this.publicId = publicId;
    this.origin = origin;
    this.externalJobId = jobId;
    this.externalAttemptId = attemptId;
    this.payloadHash = hash;
    this.payload = payload;
    this.destination = destination;
    this.deadline = deadline;
    this.acceptedAt = acceptedAt;
    this.queue = queue == null ? WorkQueue.METRICS : queue;
    this.progressAt = acceptedAt;
    this.state = LocalJobState.READY;
    this.nextAttemptAt = Instant.EPOCH;
    this.payloadBytes = payloadBytes;
    this.deliveryState = null;
  }
}
