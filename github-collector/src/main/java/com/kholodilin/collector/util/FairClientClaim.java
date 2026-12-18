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
    String authorization = authorizationKey(job.payload);
    if (authorization != null) {
      return authorization;
    }
    String destination = job.destination;
    return destination == null || destination.isBlank() ? "unknown" : destination;
  }

  /** Credential that collected the job. The callback URL is shared and is not a client. */
  static String authorizationKey(String payload) {
    if (payload == null) {
      return null;
    }
    int auth = payload.indexOf("\"authorization\"");
    if (auth < 0) {
      return null;
    }
    int end = payload.indexOf('}', auth);
    if (end < 0) {
      return null;
    }
    String block = payload.substring(auth, end);
    String context = jsonString(block, "context");
    String ref = jsonString(block, "credentialRef");
    if (context == null && ref == null) {
      return null;
    }
    return (context == null ? "" : context) + "/" + (ref == null ? "" : ref);
  }

  private static String jsonString(String block, String field) {
    String needle = "\"" + field + "\"";
    int at = block.indexOf(needle);
    if (at < 0) {
      return null;
    }
    int colon = block.indexOf(':', at + needle.length());
    if (colon < 0) {
      return null;
    }
    int open = block.indexOf('"', colon + 1);
    if (open < 0) {
      return null;
    }
    int close = block.indexOf('"', open + 1);
    if (close < 0) {
      return null;
    }
    return block.substring(open + 1, close);
  }
}
