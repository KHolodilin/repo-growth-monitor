package com.kholodilin.collector.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.model.AcceptanceSettings;
import com.kholodilin.collector.model.CapacityExceededException;

/** Pre-acceptance checks for destination and lifecycle gate. */
final class CollectorAcceptanceGuard {
  private final AcceptanceSettings acceptance;
  private final CollectorLifecycleGate gate;

  CollectorAcceptanceGuard(AcceptanceSettings acceptance, CollectorLifecycleGate gate) {
    this.acceptance = acceptance;
    this.gate = gate;
  }

  void validate(JobRequest request) {
    if (!gate.accepting()) {
      throw new CapacityExceededException("Collector is shutting down");
    }
    if (!acceptance.destinationRefs().contains(request.destinationRef())) {
      throw new IllegalArgumentException("Unknown result destination");
    }
  }
}
