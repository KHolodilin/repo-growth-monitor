package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.InMemoryJobAttemptKey;
import com.kholodilin.collector.model.InMemoryQueuedJob;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared mutable process-local state for the in-memory job queue. Ops collaborators share this
 * holder instead of taking a long parameter list of maps and counters.
 */
@Repository
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class InMemoryJobStore {
  final ConcurrentHashMap<Long, InMemoryQueuedJob> jobs = new ConcurrentHashMap<>();
  final ConcurrentHashMap<InMemoryJobAttemptKey, Long> byAttempt = new ConcurrentHashMap<>();
  final ConcurrentHashMap<UUID, Long> byPublicId = new ConcurrentHashMap<>();
  final AtomicLong ids = new AtomicLong();
  final AtomicLong totalBytes = new AtomicLong();
  final ReentrantLock lock = new ReentrantLock();
  final Clock clock;
  final JsonMapper json;
}
