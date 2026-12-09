package com.kholodilin.collector.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Per-node accept counters. Controllers/services record; the configuration layer binds these values
 * to Micrometer meters. Replaces the former static counters.
 */
@Service
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
public final class CollectorJobMetrics {
  private final AtomicLong accepted = new AtomicLong();
  private final AtomicLong rejectedCapacity = new AtomicLong();

  public void recordAccepted() {
    accepted.incrementAndGet();
  }

  public void recordRejectedCapacity() {
    rejectedCapacity.incrementAndGet();
  }

  public long accepted() {
    return accepted.get();
  }

  public long rejectedCapacity() {
    return rejectedCapacity.get();
  }
}
