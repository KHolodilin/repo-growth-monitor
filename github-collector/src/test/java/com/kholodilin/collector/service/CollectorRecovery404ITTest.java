package com.kholodilin.collector.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.configuration.CollectorMemoryConfiguration;
import com.kholodilin.collector.configuration.CollectorModuleConfiguration;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT06-shaped: status by attempt is 404-equivalent before acceptance; after accept the assignment
 * is visible and replay does not create a second collector job.
 */
class CollectorRecovery404ITTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
          .withUserConfiguration(
              CollectorModuleConfiguration.class, CollectorMemoryConfiguration.class)
          .withPropertyValues("collector.runtime.enabled=true");

  @Test
  void statusMissingUntilAcceptThenReplayPreservesIdentity() {
    runner.run(context -> {
      RecoveryService recovery = context.getBean(RecoveryService.class);
      CollectorAcceptanceService accept = context.getBean(CollectorAcceptanceService.class);
      UUID attempt = UUID.randomUUID();
      assertThat(recovery.statusByAttempt(attempt, "rgm")).isEmpty();

      JobRequest job =
          new JobRequest(
              2,
              UUID.randomUUID(),
              UUID.randomUUID(),
              attempt,
              TaskType.STATS,
              new RepositoryTarget("9", "o", "r"),
              LocalDate.parse("2026-12-15"),
              1L,
              Parameters.repository(),
              "rgm-results",
              Instant.now().plus(Duration.ofHours(2)),
              null);
      var first = accept.accept("rgm", attempt.toString(), job);
      Optional<?> after = recovery.statusByAttempt(attempt, "rgm");
      assertThat(after).isPresent();
      var replay = accept.accept("rgm", attempt.toString(), job);
      assertThat(replay.collectorJobId()).isEqualTo(first.collectorJobId());
    });
  }
}
