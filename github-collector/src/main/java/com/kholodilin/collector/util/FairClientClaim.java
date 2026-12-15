package com.kholodilin.collector.util;

import com.kholodilin.collector.model.InMemoryQueuedJob;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Intra-lane fairness: rotate among ready client keys (destination) so one noisy client cannot
 * monopolize a work queue (TZ §4.1 / U03).
 */
public final class FairClientClaim {
  private final ConcurrentHashMap<String, AtomicInteger> cursors = new ConcurrentHashMap<>();

  /**
   * Picks the next due job using weighted round-robin over distinct {@link
   * InMemoryQueuedJob#destination} values. Within one client, earliest {@code nextAttemptAt} then
   * lowest id wins.
   */
  public InMemoryQueuedJob select(String laneKey, List<InMemoryQueuedJob> ready) {
    Objects.requireNonNull(laneKey, "laneKey");
    Objects.requireNonNull(ready, "ready");
    if (ready.isEmpty()) {
      return null;
    }
    Map<String, List<InMemoryQueuedJob>> byClient = new LinkedHashMap<>();
    for (InMemoryQueuedJob job : ready) {
      String client = clientKey(job);
      byClient.computeIfAbsent(client, ignored -> new ArrayList<>()).add(job);
    }
    for (List<InMemoryQueuedJob> group : byClient.values()) {
      group.sort(
          Comparator.comparing((InMemoryQueuedJob j) -> j.nextAttemptAt)
              .thenComparingLong(j -> j.id));
    }
    List<String> clients = new ArrayList<>(byClient.keySet());
    clients.sort(String::compareTo);
    AtomicInteger cursor = cursors.computeIfAbsent(laneKey, ignored -> new AtomicInteger());
    int start = Math.floorMod(cursor.getAndIncrement(), clients.size());
    String chosen = clients.get(start);
    return byClient.get(chosen).get(0);
  }

  static String clientKey(InMemoryQueuedJob job) {
    String destination = job.destination;
    return destination == null || destination.isBlank() ? "unknown" : destination;
  }
}
