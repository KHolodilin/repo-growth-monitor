package com.kholodilin.collector.service;

import com.kholodilin.collector.util.CollectJoinCompatibility;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Process-local shared observation lease for compatible concurrent reads (TZ §7.1). Private scopes
 * must include client/origin/context in the key; public projections must not.
 */
public final class SharedObservationRegistry {
  public record Key(
      String operation,
      String host,
      String targetId,
      String view,
      String accessScope,
      String rightsVersion,
      String visibilityGeneration) {
    public Key {
      Objects.requireNonNull(operation);
      Objects.requireNonNull(host);
      Objects.requireNonNull(targetId);
      Objects.requireNonNull(view);
      Objects.requireNonNull(accessScope);
      Objects.requireNonNull(rightsVersion);
      Objects.requireNonNull(visibilityGeneration);
    }
  }

  private record Entry(long generation, Instant expiresAt, Object value) {}

  private final ConcurrentHashMap<Key, Entry> values = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<Key, Object> locks = new ConcurrentHashMap<>();
  private final AtomicLong generations = new AtomicLong();
  private final Clock clock;
  private final Duration ttl;

  public SharedObservationRegistry(Clock clock, Duration ttl) {
    this.clock = Objects.requireNonNull(clock, "clock");
    this.ttl = Objects.requireNonNull(ttl, "ttl");
    if (ttl.isNegative() || ttl.isZero()) {
      throw new IllegalArgumentException("ttl must be positive");
    }
  }

  public <T> T joinOrLoad(Key key, Class<T> type, Supplier<T> load) {
    Objects.requireNonNull(key);
    Objects.requireNonNull(type);
    Objects.requireNonNull(load);
    Instant now = clock.instant();
    Entry cached = values.get(key);
    if (cached != null && cached.expiresAt().isAfter(now) && type.isInstance(cached.value())) {
      return type.cast(cached.value());
    }
    Object gate = locks.computeIfAbsent(key, ignored -> new Object());
    synchronized (gate) {
      Entry again = values.get(key);
      if (again != null
          && again.expiresAt().isAfter(clock.instant())
          && type.isInstance(again.value())) {
        return type.cast(again.value());
      }
      T value = Objects.requireNonNull(load.get(), "observation");
      long generation = generations.incrementAndGet();
      values.put(key, new Entry(generation, clock.instant().plus(ttl), value));
      return value;
    }
  }

  /**
   * Joins only when Collect business date + configuration revision + observation key match (U28).
   * Incompatible Collect work invalidates the live entry and loads fresh.
   */
  public <T> T joinOrLoad(
      Key key,
      CollectJoinCompatibility.Key live,
      CollectJoinCompatibility.Key incoming,
      Class<T> type,
      Supplier<T> load) {
    Objects.requireNonNull(live);
    Objects.requireNonNull(incoming);
    if (!CollectJoinCompatibility.mayJoin(live, incoming)) {
      invalidate(key);
    }
    return joinOrLoad(key, type, load);
  }

  public Optional<Object> find(Key key) {
    Entry entry = values.get(key);
    if (entry == null || !entry.expiresAt().isAfter(clock.instant())) {
      return Optional.empty();
    }
    return Optional.of(entry.value());
  }

  /** Rejects a late write from a superseded owner generation. */
  public boolean complete(Key key, long generation, Object value) {
    Objects.requireNonNull(key);
    Objects.requireNonNull(value);
    Entry current = values.get(key);
    if (current != null && current.generation() > generation) {
      return false;
    }
    values.put(key, new Entry(generation, clock.instant().plus(ttl), value));
    return true;
  }

  public void invalidate(Key key) {
    values.remove(key);
  }

  public void clear() {
    values.clear();
  }
}
