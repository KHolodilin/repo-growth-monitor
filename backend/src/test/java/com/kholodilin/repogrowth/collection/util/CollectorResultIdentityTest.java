package com.kholodilin.repogrowth.collection.util;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.idempotency.exception.IdempotencyConflictException;
import com.kholodilin.repogrowth.collection.model.LockedAttemptDispatch;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CollectorResultIdentityTest {
  private static final UUID JOB = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
  private static final UUID ATTEMPT = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
  private static final UUID COLLECTOR_JOB = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
  private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

  @Test
  void requireAuthorizedRejectsMissingOrForeignNode() {
    LockedAttemptDispatch attempt =
        new LockedAttemptDispatch(ATTEMPT, 1L, "node-a", COLLECTOR_JOB, "{}");
    CollectorResultIdentity.requireAuthorized("node-a", attempt);
    assertThatThrownBy(() -> CollectorResultIdentity.requireAuthorized("node-a", null))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> CollectorResultIdentity.requireAuthorized("node-b", attempt))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void requireMatchingAcceptsAlignedIdentityAndRejectsMismatches() {
    JobRequest job = job(new RepositoryTarget("99", "acme", "demo"), TaskType.STATS);
    ResultDelivery ok = delivery(JOB, TaskType.STATS, "99", COLLECTOR_JOB);
    LockedAttemptDispatch locked =
        new LockedAttemptDispatch(ATTEMPT, 1L, "node-a", COLLECTOR_JOB, "{}");
    assertThatCode(() -> CollectorResultIdentity.requireMatching(job, ok, locked))
        .doesNotThrowAnyException();

    ResultDelivery wrongJob = delivery(UUID.randomUUID(), TaskType.STATS, "99", COLLECTOR_JOB);
    assertThatThrownBy(() -> CollectorResultIdentity.requireMatching(job, wrongJob, locked))
        .isInstanceOf(IdempotencyConflictException.class);

    ResultDelivery wrongType = delivery(JOB, TaskType.TRAFFIC, "99", COLLECTOR_JOB);
    assertThatThrownBy(() -> CollectorResultIdentity.requireMatching(job, wrongType, locked))
        .isInstanceOf(IdempotencyConflictException.class);

    ResultDelivery wrongRepo = delivery(JOB, TaskType.STATS, "100", COLLECTOR_JOB);
    assertThatThrownBy(() -> CollectorResultIdentity.requireMatching(job, wrongRepo, locked))
        .isInstanceOf(IdempotencyConflictException.class);

    JobRequest discover = job(null, TaskType.DISCOVER_REPOSITORIES);
    ResultDelivery discoverResult =
        new ResultDelivery(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            COLLECTOR_JOB,
            JOB,
            ATTEMPT,
            TaskType.DISCOVER_REPOSITORIES,
            null,
            JobState.SUCCEEDED,
            com.kholodilin.collector.contracts.CollectorProtocol.Snapshot.of(
                NOW,
                true,
                java.util.Map.of(),
                null,
                java.util.List.of(),
                java.util.List.of(),
                java.util.List.of(),
                null,
                null),
            null);
    assertThatCode(() -> CollectorResultIdentity.requireMatching(discover, discoverResult, locked))
        .doesNotThrowAnyException();

    ResultDelivery wrongCollector = delivery(JOB, TaskType.STATS, "99", UUID.randomUUID());
    assertThatThrownBy(() -> CollectorResultIdentity.requireMatching(job, wrongCollector, locked))
        .isInstanceOf(IdempotencyConflictException.class);

    LockedAttemptDispatch noCollectorJob =
        new LockedAttemptDispatch(ATTEMPT, 1L, "node-a", null, "{}");
    assertThatCode(() -> CollectorResultIdentity.requireMatching(job, ok, noCollectorJob))
        .doesNotThrowAnyException();
  }

  private static JobRequest job(RepositoryTarget repository, TaskType type) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        JOB,
        ATTEMPT,
        type,
        repository,
        LocalDate.parse("2026-12-01"),
        1L,
        Parameters.repository(),
        "rgm-results",
        NOW.plusSeconds(60),
        new AuthorizationScope(UUID.randomUUID().toString(), "owner-1"));
  }

  private static ResultDelivery delivery(
      UUID jobId, TaskType type, String githubId, UUID collectorJobId) {
    return new ResultDelivery(
        VERSION,
        UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd"),
        UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee"),
        collectorJobId,
        jobId,
        ATTEMPT,
        type,
        githubId,
        JobState.SUCCEEDED,
        com.kholodilin.collector.contracts.CollectorProtocol.Snapshot.of(
            NOW,
            true,
            java.util.Map.of(),
            null,
            java.util.List.of(),
            java.util.List.of(),
            java.util.List.of(),
            null,
            null),
        null);
  }
}
