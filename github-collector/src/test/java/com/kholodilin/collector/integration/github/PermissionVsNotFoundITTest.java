package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.GitHubFailureKind;
import com.kholodilin.collector.util.GitHubFailureKind.Kind;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * IT18-shaped: permission {@code 403} and private {@code 404} beside an allowed request do not
 * impose subject cooldown or block the allowed call (TZ §5 / §6.4).
 */
class PermissionVsNotFoundITTest {
  private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");

  @Test
  void adjacentFailuresDoNotFreezeAllowedCoreRequest() throws Exception {
    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    AtomicBoolean subjectCooldown = new AtomicBoolean();
    AtomicInteger allowed = new AtomicInteger();
    ExecutorService pool = Executors.newFixedThreadPool(3);
    CountDownLatch start = new CountDownLatch(1);

    pool.submit(
        () -> {
          start.await();
          var d =
              GitHubFailureKind.classify(
                  403, "Resource not accessible by integration", null, null, NOW);
          assertThat(d.kind()).isEqualTo(Kind.PERMISSION);
          if (d.subjectCooldown()) {
            subjectCooldown.set(true);
          }
          journal.record(NOW, "pat-a", "core", "/repos/private/r", null, 1, 403);
          return null;
        });
    pool.submit(
        () -> {
          start.await();
          var d = GitHubFailureKind.classify(404, "Not Found", null, null, NOW);
          assertThat(d.kind()).isEqualTo(Kind.NOT_FOUND);
          if (d.subjectCooldown()) {
            subjectCooldown.set(true);
          }
          journal.record(NOW, "pat-a", "core", "/repos/hidden/r", null, 1, 404);
          return null;
        });
    pool.submit(
        () -> {
          start.await();
          if (!subjectCooldown.get()) {
            allowed.incrementAndGet();
            journal.record(NOW, "pat-a", "core", "/repos/public/r", null, 1, 200);
          }
          return null;
        });

    start.countDown();
    pool.shutdown();
    assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

    assertThat(subjectCooldown.get()).isFalse();
    assertThat(allowed.get()).isEqualTo(1);
    assertThat(journal.countResource("core")).isEqualTo(3);
    assertThat(journal.snapshot().stream().filter(e -> e.status() == 200).count()).isEqualTo(1);
  }
}