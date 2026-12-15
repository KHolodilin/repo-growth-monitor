package com.kholodilin.collector.model;

/**
 * Narrow execution context for one running collection: authenticated origin and the local
 * observation-job id used for checkpoint scoping. Optional {@code onProgress} marks real collect
 * steps (new checkpoint / page) without treating lease renew as progress (TZ §8).
 */
public record CollectionContext(String trustedOrigin, long observationJobId, Runnable onProgress) {
  public CollectionContext(String trustedOrigin, long observationJobId) {
    this(trustedOrigin, observationJobId, null);
  }

  public CollectionContext {
    if (trustedOrigin == null || trustedOrigin.isBlank()) {
      throw new IllegalArgumentException("trustedOrigin required");
    }
  }

  /** Signals real observation progress when a progress callback is bound. */
  public void markProgress() {
    if (onProgress != null) {
      onProgress.run();
    }
  }
}
