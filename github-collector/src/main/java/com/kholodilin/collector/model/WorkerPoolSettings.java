package com.kholodilin.collector.model;

/**
 * Per-lane worker counts for the collector-node profile. Defaults match TZ §4 starting pools.
 *
 * @param metrics METRICS lane workers
 * @param traffic TRAFFIC lane workers
 * @param search SEARCH lane workers
 * @param heavy HEAVY lane workers
 * @param service SERVICE lane workers
 */
public record WorkerPoolSettings(int metrics, int traffic, int search, int heavy, int service) {
  public WorkerPoolSettings {
    if (metrics < 1 || traffic < 1 || search < 1 || heavy < 1 || service < 1) {
      throw new IllegalArgumentException("Each work queue needs at least one worker");
    }
    if (metrics > 32 || traffic > 32 || search > 32 || heavy > 32 || service > 32) {
      throw new IllegalArgumentException("Worker pool size exceeds hard ceiling");
    }
  }

  public static WorkerPoolSettings defaults() {
    return new WorkerPoolSettings(4, 2, 1, 1, 1);
  }

  public int workers(WorkQueue queue) {
    return switch (queue) {
      case METRICS -> metrics;
      case TRAFFIC -> traffic;
      case SEARCH -> search;
      case HEAVY -> heavy;
      case SERVICE -> service;
    };
  }
}
