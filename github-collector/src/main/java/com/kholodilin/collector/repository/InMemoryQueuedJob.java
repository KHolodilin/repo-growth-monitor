package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.DeliveryState;
import com.kholodilin.collector.model.LocalJobState;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Mutable process-local job row for {@link InMemoryJobQueue}. */
final class InMemoryQueuedJob {
  final long id;
  final UUID publicId;
  final String origin;
  final UUID externalJobId;
  final UUID externalAttemptId;
  final String payloadHash;
  final String payload;
  final String destination;
  final Instant deadline;
  final Instant acceptedAt;
  volatile LocalJobState state;

  /** Claim generation; AtomicLong avoids VO_VOLATILE_INCREMENT under concurrent readers. */
  final AtomicLong generation = new AtomicLong();

  /** Failure count for retries. */
  final AtomicInteger failures = new AtomicInteger();

  volatile String lockedBy;
  volatile Instant lockedUntil;
  volatile Instant nextAttemptAt;
  volatile UUID resultId;
  volatile UUID eventId;
  volatile String resultPayload;
  volatile int resultBytes;
  volatile long deliveryId;
  volatile DeliveryState deliveryState;

  /** Delivery claim generation. */
  final AtomicLong deliveryGeneration = new AtomicLong();

  volatile String deliveryLockedBy;
  volatile Instant deliveryLockedUntil;
  volatile Instant deliveryNextAttemptAt;
  volatile Instant archivedAt;
  volatile int payloadBytes;

  InMemoryQueuedJob(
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
    this.state = LocalJobState.READY;
    this.nextAttemptAt = Instant.EPOCH;
    this.payloadBytes = payloadBytes;
    this.deliveryState = null;
  }
}
