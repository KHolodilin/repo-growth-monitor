package com.kholodilin.collector.model;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

/** Plain, already validated assignment execution settings. */
public record ExecutionSettings(
    URI apiBaseUrl,
    Duration lease,
    Duration pollInterval,
    Duration requestTimeout,
    int maximumFailures,
    int maximumPages,
    int maximumPayloadBytes,
    WorkerPoolSettings workerPools) {
  public ExecutionSettings {
    workerPools = workerPools == null ? WorkerPoolSettings.defaults() : workerPools;
    Objects.requireNonNull(workerPools, "workerPools");
  }

  /** Backward-compatible constructor without explicit worker pools. */
  public ExecutionSettings(
      URI apiBaseUrl,
      Duration lease,
      Duration pollInterval,
      Duration requestTimeout,
      int maximumFailures,
      int maximumPages,
      int maximumPayloadBytes) {
    this(
        apiBaseUrl,
        lease,
        pollInterval,
        requestTimeout,
        maximumFailures,
        maximumPages,
        maximumPayloadBytes,
        WorkerPoolSettings.defaults());
  }
}
