package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.InMemoryObservationEntry;
import com.kholodilin.collector.model.PayloadTooLarge;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/** Process-local observation checkpoints for one RUNNING observation job. */
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@Repository
@ConditionalOnProperty(
    name = {
      "collector.runtime.enabled",
      "collector.execution.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class InMemoryObservationStore implements ObservationStore {
  private final ExecutionSettings settings;
  private final Clock clock;
  private Integer maximumOverride;
  private final ConcurrentHashMap<Long, ConcurrentHashMap<String, InMemoryObservationEntry>> byJob =
      new ConcurrentHashMap<>();
  private final ConcurrentHashMap<Long, Instant> first = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<Long, Object> locks = new ConcurrentHashMap<>();

  public InMemoryObservationStore(int maximum, Clock clock) {
    this(null, Objects.requireNonNull(clock, "clock"));
    if (maximum < 256)
      throw new IllegalArgumentException("Observation maximum must be at least 256 bytes");
    this.maximumOverride = maximum;
  }

  private int maximum() {
    if (maximumOverride != null) {
      return maximumOverride;
    }
    return settings.maximumPayloadBytes() - 512;
  }

  private static String requireKey(String key) {
    if (key == null || key.isBlank() || key.length() > 512)
      throw new IllegalArgumentException("Invalid observation key");
    return key;
  }

  @Override
  public Optional<String> find(long observationJobId, String key) {
    ConcurrentHashMap<String, InMemoryObservationEntry> map = byJob.get(observationJobId);
    if (map == null) return Optional.empty();
    InMemoryObservationEntry entry = map.get(requireKey(key));
    return entry == null ? Optional.empty() : Optional.of(entry.payload());
  }

  @Override
  public void save(long observationJobId, String key, String payload) {
    Objects.requireNonNull(payload);
    String observationKey = requireKey(key);
    int bytes = payload.getBytes(StandardCharsets.UTF_8).length;
    ConcurrentHashMap<String, InMemoryObservationEntry> map =
        byJob.computeIfAbsent(observationJobId, id -> new ConcurrentHashMap<>());
    Object lock = locks.computeIfAbsent(observationJobId, id -> new Object());
    synchronized (lock) {
      long existing =
          map.entrySet().stream()
              .filter(e -> !e.getKey().equals(observationKey))
              .mapToLong(e -> e.getValue().bytes())
              .sum();
      if (existing + bytes > maximum()) throw new PayloadTooLarge();
      Instant at = clock.instant();
      map.put(observationKey, new InMemoryObservationEntry(payload, bytes, at));
      first.putIfAbsent(observationJobId, at);
    }
  }

  @Override
  public void remove(long observationJobId, String key) {
    ConcurrentHashMap<String, InMemoryObservationEntry> map = byJob.get(observationJobId);
    if (map == null) return;
    map.remove(requireKey(key));
    if (map.isEmpty()) {
      byJob.remove(observationJobId, map);
      first.remove(observationJobId);
      locks.remove(observationJobId);
    }
  }

  @Override
  public void clearJob(long observationJobId) {
    Object lock = locks.computeIfAbsent(observationJobId, id -> new Object());
    synchronized (lock) {
      byJob.remove(observationJobId);
      first.remove(observationJobId);
      locks.remove(observationJobId);
    }
  }

  @Override
  public Instant firstObserved(long observationJobId) {
    return first.getOrDefault(observationJobId, clock.instant());
  }
}
