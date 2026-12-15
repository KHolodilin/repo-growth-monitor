package com.kholodilin.collector.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.service.SharedObservationRegistry.Key;
import com.kholodilin.collector.util.CollectJoinCompatibility;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** U20 — equivalent keys coalesce; private scopes stay isolated. */
class SharedObservationRegistryTest {
  @Test
  void coalescesIdenticalKeysOnce() {
    Clock clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    SharedObservationRegistry registry =
        new SharedObservationRegistry(clock, Duration.ofSeconds(30));
    AtomicInteger loads = new AtomicInteger();
    Key key = new Key("repository", "api.github.com", "1", "v1", "public", "rv1", "vg1");
    String a =
        registry.joinOrLoad(
            key,
            String.class,
            () -> {
              loads.incrementAndGet();
              return "payload";
            });
    String b =
        registry.joinOrLoad(
            key,
            String.class,
            () -> {
              loads.incrementAndGet();
              return "other";
            });
    assertThat(a).isEqualTo("payload");
    assertThat(b).isEqualTo("payload");
    assertThat(loads.get()).isEqualTo(1);
  }

  @Test
  void privateScopesDoNotShare() {
    Clock clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    SharedObservationRegistry registry =
        new SharedObservationRegistry(clock, Duration.ofSeconds(30));
    Key a = new Key("repository", "api.github.com", "1", "v1", "client-a", "rv1", "vg1");
    Key b = new Key("repository", "api.github.com", "1", "v1", "client-b", "rv1", "vg1");
    assertThat(registry.joinOrLoad(a, String.class, () -> "A")).isEqualTo("A");
    assertThat(registry.joinOrLoad(b, String.class, () -> "B")).isEqualTo("B");
  }

  @Test
  void lateOwnerCannotOverwriteNewerGeneration() {
    Clock clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    SharedObservationRegistry registry =
        new SharedObservationRegistry(clock, Duration.ofSeconds(30));
    Key key = new Key("repository", "api.github.com", "1", "v1", "public", "rv1", "vg1");
    registry.joinOrLoad(key, String.class, () -> "fresh");
    assertThat(registry.complete(key, 0L, "stale")).isFalse();
    assertThat(registry.find(key)).contains("fresh");
  }

  @Test
  void invalidateAndCompleteRefresh() {
    Clock clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    SharedObservationRegistry registry =
        new SharedObservationRegistry(clock, Duration.ofSeconds(30));
    Key key = new Key("repository", "api.github.com", "2", "v1", "public", "rv1", "vg1");
    registry.joinOrLoad(key, String.class, () -> "a");
    assertThat(registry.complete(key, 5L, "b")).isTrue();
    assertThat(registry.find(key)).contains("b");
    registry.invalidate(key);
    assertThat(registry.find(key)).isEmpty();
    registry.joinOrLoad(key, String.class, () -> "c");
    registry.clear();
    assertThat(registry.find(key)).isEmpty();
  }

  @Test
  void incompatibleCollectDateForcesFreshLoad() {
    Clock clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    SharedObservationRegistry registry =
        new SharedObservationRegistry(clock, Duration.ofSeconds(30));
    Key key = new Key("search", "api.github.com", "q", "v1", "public", "rv1", "vg1");
    AtomicInteger loads = new AtomicInteger();
    CollectJoinCompatibility.Key live =
        new CollectJoinCompatibility.Key(LocalDate.parse("2026-12-15"), 1L, "search|q");
    CollectJoinCompatibility.Key nextDay =
        new CollectJoinCompatibility.Key(LocalDate.parse("2026-12-16"), 1L, "search|q");
    registry.joinOrLoad(
        key,
        live,
        live,
        String.class,
        () -> {
          loads.incrementAndGet();
          return "day-1";
        });
    String fresh =
        registry.joinOrLoad(
            key,
            live,
            nextDay,
            String.class,
            () -> {
              loads.incrementAndGet();
              return "day-2";
            });
    assertThat(fresh).isEqualTo("day-2");
    assertThat(loads.get()).isEqualTo(2);
  }
}
