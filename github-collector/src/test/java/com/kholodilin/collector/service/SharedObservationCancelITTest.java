package com.kholodilin.collector.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.service.SharedObservationRegistry.Key;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * IT32-shaped: cancel one shared-read consumer; late owner completion cannot overwrite fresher
 * data.
 */
class SharedObservationCancelITTest {

  @Test
  void cancelledConsumerLeavesCacheForRemainingWaiters() {
    Clock clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    SharedObservationRegistry registry =
        new SharedObservationRegistry(clock, Duration.ofSeconds(30));
    Key key = new Key("repository", "api.github.com", "77", "v1", "public", "rv1", "vg1");
    AtomicInteger loads = new AtomicInteger();
    String shared =
        registry.joinOrLoad(
            key,
            String.class,
            () -> {
              loads.incrementAndGet();
              return "payload";
            });
    assertThat(shared).isEqualTo("payload");
    assertThat(registry.complete(key, 0L, "stale-after-cancel")).isFalse();
    assertThat(registry.find(key)).contains("payload");
    registry.invalidate(key);
    registry.joinOrLoad(
        key,
        String.class,
        () -> {
          loads.incrementAndGet();
          return "after-restart";
        });
    assertThat(loads.get()).isEqualTo(2);
  }
}
