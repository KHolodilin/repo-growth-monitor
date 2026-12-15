package com.kholodilin.collector.repository;

import static com.kholodilin.collector.repository.JobQueue.Lease;
import static com.kholodilin.collector.repository.JobQueue.Submission;
import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.WorkQueue;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** U01/U02 — lane isolation: SEARCH backlog does not claim METRICS workers. */
class WorkQueueClaimTest {
  private static final Duration LEASE = Duration.ofMinutes(1);
  private static final Instant DEADLINE = Instant.parse("2027-01-01T00:00:00Z");

  private InMemoryJobQueue queue;

  @BeforeEach
  void setUp() {
    var settings =
        new com.kholodilin.collector.model.InMemoryJobQueueSettings(100, 1 << 20, 1 << 16);
    var store =
        new InMemoryJobStore(
            Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC),
            JsonMapper.builder().build());
    queue =
        new InMemoryJobQueue(
            store,
            new InMemoryJobAcceptor(settings, store),
            new InMemoryJobLeaseOps(settings, store),
            new InMemoryJobDeliveryOps(store),
            new InMemoryJobQueries(store));
  }

  @Test
  void metricsWorkerIgnoresSearchBacklog() {
    accept(WorkQueue.SEARCH, "{\"type\":\"SEARCH_QUERY\"}");
    accept(WorkQueue.SEARCH, "{\"type\":\"TOPIC_WATCH\"}");
    assertThat(queue.claim("metrics-1", LEASE, WorkQueue.METRICS)).isEmpty();
    Lease search = queue.claim("search-1", LEASE, WorkQueue.SEARCH).orElseThrow();
    assertThat(search.payload()).contains("SEARCH_QUERY");
  }

  @Test
  void trafficAndMetricsClaimIndependently() {
    accept(WorkQueue.METRICS, "{\"type\":\"STATS\"}");
    accept(WorkQueue.TRAFFIC, "{\"type\":\"TRAFFIC\"}");
    Lease metrics = queue.claim("m1", LEASE, WorkQueue.METRICS).orElseThrow();
    Lease traffic = queue.claim("t1", LEASE, WorkQueue.TRAFFIC).orElseThrow();
    assertThat(metrics.payload()).contains("STATS");
    assertThat(traffic.payload()).contains("TRAFFIC");
  }

  @Test
  void capacityStillAppliesAcrossLanes() {
    var settings = new com.kholodilin.collector.model.InMemoryJobQueueSettings(2, 1 << 20, 1 << 16);
    var store =
        new InMemoryJobStore(
            Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC),
            JsonMapper.builder().build());
    queue =
        new InMemoryJobQueue(
            store,
            new InMemoryJobAcceptor(settings, store),
            new InMemoryJobLeaseOps(settings, store),
            new InMemoryJobDeliveryOps(store),
            new InMemoryJobQueries(store));
    accept(WorkQueue.METRICS, "a");
    accept(WorkQueue.SEARCH, "b");
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> accept(WorkQueue.TRAFFIC, "c"))
        .isInstanceOf(com.kholodilin.collector.model.CapacityExceededException.class);
  }

  private void accept(WorkQueue lane, String payload) {
    queue.accept(
        new Submission(
            "rgm", UUID.randomUUID(), UUID.randomUUID(), payload, "rgm-results", DEADLINE, lane));
  }
}
