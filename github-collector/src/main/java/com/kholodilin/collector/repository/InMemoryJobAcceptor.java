package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.AttemptConflictException;
import com.kholodilin.collector.model.CapacityExceededException;
import com.kholodilin.collector.model.InMemoryJobAttemptKey;
import com.kholodilin.collector.model.InMemoryJobQueueSettings;
import com.kholodilin.collector.repository.JobQueue.Accepted;
import com.kholodilin.collector.repository.JobQueue.Submission;
import com.kholodilin.collector.util.InMemoryJobSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/** Accepts new submissions into the process-local job maps. */
@Slf4j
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
      log.warn(
          "Accept denied: request bytes={} exceed maxRequestBytes={} origin={} attemptId={}",
          requestBytes,
          settings.maxRequestBytes(),
          s.origin(),
          s.attemptId());
      throw new CapacityExceededException("Request exceeds maxRequestBytes");
    }
    String digest = InMemoryJobSupport.hash(s.payload(), s.destination(), s.deadline());
    InMemoryJobAttemptKey key = new InMemoryJobAttemptKey(s.origin(), s.attemptId());
    try {
      return store.locked(
          () -> {
            Accepted replay = store.replayIfPresent(key, digest, s.jobId());
            if (replay != null) {
              return replay;
            }
            return store.insertReady(s, key, digest, requestBytes, settings);
          });
    } catch (CapacityExceededException capacity) {
      log.warn(
          "Accept denied: capacity origin={} attemptId={} jobs={} bytes={} message={}",
          s.origin(),
          s.attemptId(),
          store.jobCount(),
          store.totalBytes(),
          capacity.getMessage());
      throw capacity;
    } catch (AttemptConflictException conflict) {
      log.warn(
          "Accept denied: attempt conflict origin={} attemptId={} jobId={}",
          s.origin(),
          s.attemptId(),
          s.jobId());
      throw conflict;
    } catch (RuntimeException error) {
      log.error(
          "Accept failed origin={} attemptId={} jobId={}",
          s.origin(),
          s.attemptId(),
          s.jobId(),
          error);
      throw error;
    }
  }
}
