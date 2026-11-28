package com.kholodilin.repogrowth.common.config;

import com.kholodilin.repogrowth.common.model.CollectionSettings;
import java.time.Duration;
import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "collection")
public record CollectionProperties(int workers, Duration jobLease, Planner planner) {
  public record Planner(
      boolean enabled, LocalTime from, LocalTime to, Duration interval, Duration snapshotInterval) {
    public Planner {
      if (snapshotInterval == null || snapshotInterval.compareTo(Duration.ofMinutes(1)) < 0) {
        throw new IllegalArgumentException(
            "collection.planner.snapshot-interval must be at least 1 minute");
      }
    }
  }

  public CollectionSettings toSettings(boolean roleEnabled) {
    Planner p = planner;
    return new CollectionSettings(
        workers,
        jobLease,
        new CollectionSettings.Planner(
            p.enabled(), p.from(), p.to(), p.interval(), p.snapshotInterval()),
        roleEnabled);
  }
}
