package com.kholodilin.repogrowth.common.logging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PostConstruct;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
public class AppMetrics {

  private final MeterRegistry registry;
  private final AtomicInteger trackedRepositories = new AtomicInteger(0);

  @PostConstruct
  void bindGauges() {
    Gauge.builder("repositories.tracked", trackedRepositories, AtomicInteger::get)
        .description("Number of tracked repositories")
        .register(registry);
  }

  public void setTrackedRepositories(int count) {
    bindGaugesOnce();
    trackedRepositories.set(count);
  }

  private void bindGaugesOnce() {
    if (registry.find("repositories.tracked").gauge() == null) {
      bindGauges();
    }
  }

  public Timer.Sample startTimer() {
    return Timer.start(registry);
  }

  public void recordDuration(Timer.Sample sample, String metric) {
    sample.stop(Timer.builder(metric).register(registry));
  }

  public void collectionJobs(String status, Supplier<Number> supplier) {
    Gauge.builder("collection.jobs." + status.toLowerCase(), supplier).register(registry);
  }
}
