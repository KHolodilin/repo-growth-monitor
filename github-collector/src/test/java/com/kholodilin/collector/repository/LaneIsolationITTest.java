package com.kholodilin.collector.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.WorkQueue;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT-shaped lane isolation (Surefire picks {@code *ITTest}): SEARCH backlog must not block METRICS
 * claims under concurrent workers (A01 / IT04 capacity sibling).
 */
class LaneIsolationITTest {
  private static final Duration LEASE = Duration.ofMinutes(1);
  private static final Instant DEADLINE = Instant.parse("2027-01-01T00:00:00Z");

  private InMemoryJobQueue queue;

  @BeforeEach
  void setUp() {
    var settings =
        new com.kholodilin.collector.model.InMemoryJobQueueSettings(200, 1 << 22, 1 << 16);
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
  void metricsClaimsProceedWhileSearchBacklogIsLarge() throws Exception {
    for (int i = 0; i < 80; i++) {
      accept(WorkQueue.SEARCH, "{\"type\":\"SEARCH_QUERY\",\"n\":" + i + "}");
    }
    for (int i = 0; i < 8; i++) {
      accept(WorkQueue.METRICS, "{\"type\":\"STATS\",\"n\":" + i + "}");
    }
    ExecutorService pool = Executors.newFixedThreadPool(6);
    CountDownLatch start = new CountDownLatch(1);
    AtomicInteger metricsClaimed = new AtomicInteger();
    List<Future<?>> futures = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      int worker = i;
      futures.add(
          pool.submit(
              () -> {
                start.await();
                for (int n = 0; n < 4; n++) {
                  queue
                      .claim("metrics-" + worker, LEASE, WorkQueue.METRICS)
                      .ifPresent(
                          lease -> {
                            metricsClaimed.incrementAndGet();
                            assertThat(lease.payload()).contains("STATS");
                          });
                }
                return null;
              }));
    }
    futures.add(
        pool.submit(
            () -> {
              start.await();
              for (int n = 0; n < 20; n++) {
                queue.claim("search-1", LEASE, WorkQueue.SEARCH);
              }
              return null;
            }));
    start.countDown();
    for (Future<?> f : futures) {
      f.get(5, TimeUnit.SECONDS);
    }
    assertThat(metricsClaimed.get()).isEqualTo(8);
    pool.shutdownNow();
  }

  private void accept(WorkQueue lane, String payload) {
    queue.accept(
        new JobQueue.Submission(
            "rgm", UUID.randomUUID(), UUID.randomUUID(), payload, "rgm-results", DEADLINE, lane));
  }
}
