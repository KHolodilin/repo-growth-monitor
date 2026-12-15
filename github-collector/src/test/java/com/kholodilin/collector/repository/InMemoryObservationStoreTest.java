package com.kholodilin.collector.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.model.PayloadTooLarge;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;

class InMemoryObservationStoreTest {
  @Test
  void savesFindsAndRemovesPerJob() {
    var store = new InMemoryObservationStore(1024, Clock.systemUTC());

    store.save(1, "k", "payload");

    assertThat(store.find(1, "k")).contains("payload");
    assertThat(store.find(2, "k")).isEmpty();
    assertThat(store.find(1, "missing")).isEmpty();
    store.remove(1, "k");
    assertThat(store.find(1, "k")).isEmpty();
    store.remove(2, "k");
  }

  @Test
  void clearJobFreesAllCheckpointsForTerminalWork() {
    var store = new InMemoryObservationStore(1024, Clock.systemUTC());
    store.save(1, "a", "1");
    store.save(1, "b", "2");
    store.save(2, "a", "keep");

    store.clearJob(1);

    assertThat(store.find(1, "a")).isEmpty();
    assertThat(store.find(1, "b")).isEmpty();
    assertThat(store.find(2, "a")).contains("keep");
  }

  @Test
  void firstObservedIsStableUntilTheLastCheckpointIsRemoved() {
    Instant t0 = Instant.parse("2026-06-01T12:00:00Z");
    MutableClock clock = new MutableClock(t0);
    var store = new InMemoryObservationStore(1024, clock);

    store.save(1, "a", "1");
    Instant first = store.firstObserved(1);
    clock.advance(ChronoUnit.SECONDS.getDuration().multipliedBy(5));
    store.save(1, "b", "2");

    assertThat(store.firstObserved(1)).isEqualTo(first);
    store.remove(1, "a");
    assertThat(store.firstObserved(1)).isEqualTo(first);
    store.remove(1, "b");
    assertThat(store.firstObserved(1)).isEqualTo(clock.instant());
    assertThat(store.firstObserved(1)).isAfter(first);
  }

  @Test
  void totalBytesPerJobAreBoundedAndOverwritesReplaceTheirOwnShare() {
    var store = new InMemoryObservationStore(256, Clock.systemUTC());

    store.save(1, "a", "x".repeat(200));
    assertThatThrownBy(() -> store.save(1, "b", "y".repeat(100)))
        .isInstanceOf(PayloadTooLarge.class);
    store.save(1, "a", "z".repeat(250));

    assertThat(store.find(1, "a")).contains("z".repeat(250));
    assertThat(store.find(1, "b")).isEmpty();
  }

  @Test
  void rejectsInvalidKeysAndTooSmallLimits() {
    var store = new InMemoryObservationStore(256, Clock.systemUTC());

    assertThatThrownBy(() -> store.save(1, " ", "x")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> store.save(1, null, "x")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> store.save(1, "k".repeat(513), "x"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> store.save(1, "k", null)).isInstanceOf(NullPointerException.class);
    store.save(1, "k", "x");
    assertThatThrownBy(() -> store.find(1, "")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new InMemoryObservationStore(255, Clock.systemUTC()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** Controllable clock for deterministic firstObserved assertions. */
  private static final class MutableClock extends Clock {
    private Instant instant;

    MutableClock(Instant instant) {
      this.instant = instant;
    }

    void advance(java.time.Duration by) {
      instant = instant.plus(by);
    }

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return instant;
    }
  }
}
