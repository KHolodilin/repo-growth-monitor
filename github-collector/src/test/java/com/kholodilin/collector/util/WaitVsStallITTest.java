package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.WaitVsStallPolicy.Verdict;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * IT08-shaped: planned WAIT longer than {@code stalledAfter} stays healthy while a heartbeating but
 * stale neighbour is classified stalled (TZ §8 / U30).
 */
class WaitVsStallITTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final Duration STALL = Duration.ofSeconds(30);

  @Test
  void concurrentWaitAndStallWorkersClassifyIndependently() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    List<Verdict> verdicts = new ArrayList<>();

    pool.submit(
        () -> {
          start.await();
          Verdict v =
              WaitVsStallPolicy.classify(
                  NOW, NOW.minusSeconds(120), NOW.plusSeconds(90), null, STALL);
          verdicts.add(v);
          return null;
        });
    pool.submit(
        () -> {
          start.await();
          Verdict v =
              WaitVsStallPolicy.classify(
                  NOW, NOW.minusSeconds(60), null, NOW.plusSeconds(20), STALL);
          verdicts.add(v);
          return null;
        });

    start.countDown();
    pool.shutdown();
    assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

    assertThat(verdicts).containsExactlyInAnyOrder(Verdict.HEALTHY_WAIT, Verdict.STALLED);
    assertThat(verdicts.stream().filter(v -> v == Verdict.HEALTHY_WAIT).count()).isOne();
    assertThat(verdicts.stream().filter(v -> v == Verdict.STALLED).count()).isOne();
  }
}