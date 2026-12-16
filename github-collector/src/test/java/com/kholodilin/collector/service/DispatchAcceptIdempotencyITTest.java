package com.kholodilin.collector.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.configuration.CollectorMemoryConfiguration;
import com.kholodilin.collector.configuration.CollectorModuleConfiguration;
import com.kholodilin.collector.contracts.CollectorProtocol.JobAccepted;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.logging.CollectorMdc;
import com.kholodilin.idempotency.exception.IdempotencyConflictException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT03-shaped: duplicate delivery replays; conflicting payload at the same attempt id is rejected.
 */
class DispatchAcceptIdempotencyITTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
          .withUserConfiguration(
              CollectorModuleConfiguration.class, CollectorMemoryConfiguration.class)
          .withPropertyValues("collector.runtime.enabled=true");

  @AfterEach
  void clearRequestMdc() {
    CollectorMdc.clear();
  }

  private static JobRequest request(UUID attempt, String owner) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        attempt,
        TaskType.STATS,
        new RepositoryTarget("1", owner, "repo"),
        LocalDate.parse("2026-12-15"),
        1L,
        Parameters.repository(),
        "rgm-results",
        Instant.now().plus(Duration.ofHours(6)),
        null);
  }

  @Test
  void concurrentDuplicatesReplayOneAcceptance() throws Exception {
    runner.run(context -> {
      var service = context.getBean(CollectorAcceptanceService.class);
      UUID attempt = UUID.randomUUID();
      JobRequest body = request(attempt, "same");
      ExecutorService pool = Executors.newFixedThreadPool(4);
      try {
        List<Future<JobAccepted>> tasks =
            java.util.stream.IntStream.range(0, 8)
                .mapToObj(i -> pool.submit(() -> service.accept("rgm", attempt.toString(), body)))
                .toList();
        UUID first = tasks.getFirst().get(5, TimeUnit.SECONDS).collectorJobId();
        for (Future<JobAccepted> future : tasks) {
          assertThat(future.get(5, TimeUnit.SECONDS).collectorJobId()).isEqualTo(first);
        }
      } finally {
        pool.shutdownNow();
        assertThat(pool.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
      }
    });
  }

  @Test
  void payloadConflictAtSameAttemptKeyIsRejected() {
    runner.run(context -> {
      var service = context.getBean(CollectorAcceptanceService.class);
      UUID attempt = UUID.randomUUID();
      service.accept("rgm", attempt.toString(), request(attempt, "owner-a"));
      assertThatThrownBy(
              () -> service.accept("rgm", attempt.toString(), request(attempt, "owner-b")))
          .isInstanceOf(IdempotencyConflictException.class);
    });
  }
}
