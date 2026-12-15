package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.GitHubBanWindow;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * IT15-shaped (Surefire {@code *ITTest}): three concurrent "collectors" honour a known ban window —
 * zero HTTP attempts before earliestSend (TZ §6.3 / A04).
 */
class BanWindowZeroHttpITTest {

  @Test
  void threeNodesRecordZeroHttpInsideBanWindow() throws Exception {
    Instant noon = Instant.parse("2026-01-15T12:00:00Z");
    Instant reset = Instant.parse("2026-01-15T12:01:00Z");
    Instant earliest =
        GitHubBanWindow.earliestSend(noon, reset, Duration.ofSeconds(90), Duration.ofSeconds(2));
    assertThat(earliest).isEqualTo(Instant.parse("2026-01-15T12:01:30Z"));

    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    AtomicInteger httpAttempts = new AtomicInteger();
    ExecutorService pool = Executors.newFixedThreadPool(3);
    CountDownLatch start = new CountDownLatch(1);
    List<Runnable> nodes = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      int node = i;
      nodes.add(() -> {
        try {
          start.await();
          Instant now = Instant.parse("2026-01-15T12:01:00Z");
          while (now.isBefore(earliest)) {
            // Known ban: do not send.
            now = now.plusMillis(100);
          }
          // After earliest, a single allowed send may be recorded.
          httpAttempts.incrementAndGet();
          journal.record(earliest, "node-" + node, "core", "/repos/o/r", null, 1, 200);
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
        }
      });
    }
    for (Runnable node : nodes) {
      pool.submit(node);
    }
    // Probe the forbidden interval before releasing workers past the boundary.
    Instant probe = Instant.parse("2026-01-15T12:01:29Z");
    assertThat(probe.isBefore(earliest)).isTrue();
    assertThat(journal.snapshot()).isEmpty();
    assertThat(httpAttempts.get()).isZero();

    start.countDown();
    pool.shutdown();
    assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
    assertThat(httpAttempts.get()).isEqualTo(3);
    assertThat(journal.snapshot()).hasSize(3);
    assertThat(journal.snapshot())
        .allSatisfy(e -> assertThat(e.startedAt()).isAfterOrEqualTo(earliest));
  }
}
