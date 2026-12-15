package com.kholodilin.collector.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.integration.github.GitHubSimulatorJournal;
import com.kholodilin.collector.model.WorkQueue;
import com.kholodilin.collector.util.HttpSlotFairScheduler;
import java.time.Duration;
import java.time.Instant;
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
 * IT16-shaped: search budget WAIT + large SEARCH backlog must not block core on another lane or
 * identity. Representative backlog (200 jobs); core HTTP proceeds while search acquire is gated.
 */
class SearchBacklogIsolationITTest {
  private static final Duration LEASE = Duration.ofMinutes(1);
  private static final Instant DEADLINE = Instant.parse("2027-01-01T00:00:00Z");

  private InMemoryJobQueue queue;

  @BeforeEach
  void setUp() {
    var settings =
        new com.kholodilin.collector.model.InMemoryJobQueueSettings(400, 1 << 22, 1 << 16);
    var store =
        new InMemoryJobStore(
            java.time.Clock.fixed(
                Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC),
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
  void coreHttpWhileSearchBacklogAndSearchWait() throws Exception {
    for (int i = 0; i < 200; i++) {
      accept(WorkQueue.SEARCH, "{\"type\":\"SEARCH_QUERY\",\"n\":" + i + "}");
    }
    for (int i = 0; i < 12; i++) {
      accept(WorkQueue.METRICS, "{\"type\":\"STATS\",\"n\":" + i + "}");
    }

    HttpSlotFairScheduler slots = new HttpSlotFairScheduler();
    slots.markReady(WorkQueue.METRICS);
    slots.markNotReady(WorkQueue.SEARCH);
    assertThat(slots.nextGrants(12, List.of(WorkQueue.METRICS)))
        .hasSize(12)
        .allMatch(q -> q == WorkQueue.METRICS);
    assertThat(slots.tryAcquire(WorkQueue.SEARCH)).isFalse();

    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    AtomicInteger metricsClaimed = new AtomicInteger();
    AtomicInteger coreHttp = new AtomicInteger();
    Instant now = Instant.parse("2026-06-01T12:00:00Z");

    ExecutorService pool = Executors.newFixedThreadPool(5);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<?>> futures = new ArrayList<>();
    for (int w = 0; w < 3; w++) {
      final int worker = w;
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
                            if (slots.tryAcquire(WorkQueue.METRICS)) {
                              coreHttp.incrementAndGet();
                              journal.record(now, "client-b", "core", "/repos/o/r", null, 1, 200);
                            }
                          });
                }
                return null;
              }));
    }
    futures.add(
        pool.submit(
            () -> {
              start.await();
              for (int n = 0; n < 30; n++) {
                queue.claim("search-worker", LEASE, WorkQueue.SEARCH);
              }
              return null;
            }));
    start.countDown();
    for (Future<?> f : futures) {
      f.get(8, TimeUnit.SECONDS);
    }
    pool.shutdownNow();

    assertThat(metricsClaimed.get()).isEqualTo(12);
    assertThat(coreHttp.get()).isGreaterThanOrEqualTo(1);
    assertThat(journal.countResource("search")).isZero();
    assertThat(journal.countResource("core")).isGreaterThanOrEqualTo(1);
  }

  private void accept(WorkQueue lane, String payload) {
    queue.accept(
        new JobQueue.Submission(
            "rgm", UUID.randomUUID(), UUID.randomUUID(), payload, "rgm-results", DEADLINE, lane));
  }
}