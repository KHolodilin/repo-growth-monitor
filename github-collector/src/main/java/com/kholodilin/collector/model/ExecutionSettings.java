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
    WorkerPoolSettings workerPools,
    PublicAccessSettings publicAccess) {
  public ExecutionSettings {
    workerPools = workerPools == null ? WorkerPoolSettings.defaults() : workerPools;
    publicAccess = publicAccess == null ? PublicAccessSettings.disabled() : publicAccess;
    Objects.requireNonNull(workerPools, "workerPools");
    Objects.requireNonNull(publicAccess, "publicAccess");
  }

  /** Backward-compatible constructor without explicit worker pools / public access. */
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
        WorkerPoolSettings.defaults(),
        PublicAccessSettings.disabled());
  }

  /** Backward-compatible constructor with worker pools but default (disabled) public access. */
  public ExecutionSettings(
      URI apiBaseUrl,
      Duration lease,
      Duration pollInterval,
      Duration requestTimeout,
      int maximumFailures,
      int maximumPages,
      int maximumPayloadBytes,
      WorkerPoolSettings workerPools) {
    this(
        apiBaseUrl,
        lease,
        pollInterval,
        requestTimeout,
        maximumFailures,
        maximumPages,
        maximumPayloadBytes,
        workerPools,
        PublicAccessSettings.disabled());
  }
}
