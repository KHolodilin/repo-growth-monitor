package com.kholodilin.collector.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.model.AcceptanceSettings;
import com.kholodilin.collector.model.CapacityExceededException;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Pre-acceptance checks for destination and lifecycle gate. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
public final class CollectorAcceptanceGuard {
  private final AcceptanceSettings acceptance;
  private final CollectorLifecycleGate gate;

  public void validate(JobRequest request) {
    if (!gate.accepting()) {
      throw new CapacityExceededException("Collector is shutting down");
    }
    if (!acceptance.destinationRefs().contains(request.destinationRef())) {
      throw new IllegalArgumentException("Unknown result destination");
    }
  }
}
