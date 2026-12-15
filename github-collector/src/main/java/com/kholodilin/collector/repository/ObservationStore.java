package com.kholodilin.collector.repository;

import java.util.Optional;

/** Bounded per-job observation checkpoints held while a collection is running. */
public interface ObservationStore {
  Optional<String> find(long observationJobId, String key);

  void save(long observationJobId, String key, String payload);

  void remove(long observationJobId, String key);

  /** Drop every checkpoint for a terminal observation job; RETRY callers must not invoke this. */
  void clearJob(long observationJobId);

  /** First observation time for the job; implementations must not invent wall-clock now. */
  java.time.Instant firstObserved(long observationJobId);
}
