package com.kholodilin.collector.integration.github;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Independent request journal for collector IT GitHub simulators (TZ §12.1). Records start time,
 * safe source alias, resource, page, cost and response code — never tokens.
 */
public final class GitHubSimulatorJournal {
  public record Entry(
      Instant startedAt,
      String sourceAlias,
      String resource,
      String path,
      Integer page,
      int cost,
      int status) {
    public Entry {
      Objects.requireNonNull(startedAt);
      Objects.requireNonNull(sourceAlias);
      Objects.requireNonNull(resource);
      Objects.requireNonNull(path);
    }
  }

  private final CopyOnWriteArrayList<Entry> entries = new CopyOnWriteArrayList<>();

  public void record(
      Instant startedAt,
      String sourceAlias,
      String resource,
      String path,
      Integer page,
      int cost,
      int status) {
    entries.add(new Entry(startedAt, sourceAlias, resource, path, page, cost, status));
  }

  public List<Entry> snapshot() {
    return Collections.unmodifiableList(new ArrayList<>(entries));
  }

  public long countResource(String resource) {
    return entries.stream().filter(e -> e.resource().equals(resource)).count();
  }

  public long countPathPrefix(String prefix) {
    return entries.stream().filter(e -> e.path().startsWith(prefix)).count();
  }

  public void clear() {
    entries.clear();
  }
}
