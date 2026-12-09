package com.kholodilin.collector.model;

/**
 * Capacity bounds for the process-local job queue. Validated once at construction so collaborators
 * do not re-check limits.
 */
public record InMemoryJobQueueSettings(int maxJobs, long maxQueueBytes, int maxRequestBytes) {
  public InMemoryJobQueueSettings {
    if (maxJobs < 1 || maxQueueBytes < 1024 || maxRequestBytes < 256) {
      throw new IllegalArgumentException("Invalid queue capacity");
    }
  }
}
