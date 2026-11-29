package com.kholodilin.repogrowth.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class AppMetricsTest {
  @Test
  void recordsTrackedRepositoriesAndTimers() {
    var registry = new SimpleMeterRegistry();
    var metrics = new AppMetrics(registry);
    metrics.setTrackedRepositories(3);
    assertThat(registry.get("repositories.tracked").gauge().value()).isEqualTo(3);
    var sample = metrics.startTimer();
    metrics.recordDuration(sample, "collection.duration");
    assertThat(registry.get("collection.duration").timer().count()).isEqualTo(1);
    metrics.collectionJobs("READY", () -> 4);
    assertThat(registry.get("collection.jobs.ready").gauge().value()).isEqualTo(4);
  }
}
