package com.kholodilin.repogrowth.collection.service;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchSendResult;
import com.kholodilin.repogrowth.collection.repository.DispatchRepository;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT07 — two recovery transactions inspect one failed node. The outage is counted once, one new
 * attempt becomes current, and a late acceptance of the old generation is rejected.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.allow-http=true",
      "rgm.orchestration.recovery.enabled=true",
      "rgm.orchestration.recovery.node-interval=1s",
      "rgm.orchestration.recovery.minimum-age=0s",
      "rgm.orchestration.recovery.stalled-after=5s",
      "rgm.orchestration.recovery.failure-threshold=2",
      "rgm.orchestration.recovery.tick-interval=60000",
      "rgm.orchestration.nodes[0].key=it07a",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=http://127.0.0.1:18081",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].service-token=service-test-secret-012345678901234567",
      "rgm.orchestration.nodes[0].resolve-token=resolve-test-secret-012345678901234567",
      "rgm.orchestration.nodes[1].key=it07b",
      "rgm.orchestration.nodes[1].pool=default",
      "rgm.orchestration.nodes[1].endpoint=https://it07-b.example",
      "rgm.orchestration.nodes[1].enabled=true",
      "rgm.orchestration.nodes[1].service-token=node-b-service-token-012345678901234",
      "rgm.orchestration.nodes[1].resolve-token=node-b-resolve-token-012345678901234"
    })
class FailedNodeReassignmentIT extends AbstractPostgresTest {
  static final int FAILED_NODE_PORT = 18081;
  static final WireMockServer SERVER = new WireMockServer(wireMockConfig().port(FAILED_NODE_PORT));

  static {
    SERVER.start();
  }

  @AfterAll
  static void stopServer() {
    SERVER.stop();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;
  @Autowired CollectorNodeMonitor monitor;
  @Autowired DispatchRepository dispatch;

  @BeforeEach
  void isolateOrchestration() {
    SERVER.resetAll();
    SERVER.stubFor(get(urlMatching("/internal/v1/.*")).willReturn(aResponse().withStatus(503)));
    jdbc.execute(
        """
        TRUNCATE collector_node_health,collector_result_receipt,collector_dispatch,collection_attempt,
        collection_task,collection_request,collector_node RESTART IDENTITY
        """);
  }

  @Test
  void twoBackendsCountOneFailureAndRejectTheOldGeneration() throws Exception {
    for (int round = 0; round < 10; round++) {
      isolateOrchestration();
      Seeded seeded = seed(round);
      try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
        CyclicBarrier start = new CyclicBarrier(2);
        var first =
            pool.submit(() -> {
              start.await(10, TimeUnit.SECONDS);
              monitor.tick();
              return null;
            });
        var second =
            pool.submit(() -> {
              start.await(10, TimeUnit.SECONDS);
              monitor.tick();
              return null;
            });
        first.get(20, TimeUnit.SECONDS);
        second.get(20, TimeUnit.SECONDS);
      }
      assertThat(failures(seeded.attemptId())).isEqualTo(3);
      assertThat(nodeFailures("it07a")).isEqualTo(3);
      assertThat(attemptState(seeded.attemptId())).isEqualTo("SUPERSEDED");
      assertThat(dispatchState(seeded.attemptId())).isEqualTo("BLOCKED");
      UUID current = currentAttempt(seeded.jobId());
      assertThat(current).isNotEqualTo(seeded.attemptId());
      assertThat(assignedAttempts(seeded.taskId())).isEqualTo(1);
      assertThat(
              dispatch.acknowledge(
                  claim(seeded),
                  new DispatchSendResult.Accepted(
                      seeded.jobId(), seeded.attemptId(), UUID.randomUUID(), Instant.now())))
          .isFalse();
    }
  }

  private Seeded seed(int round) {
    long owner =
        jdbc.queryForObject(
            """
            INSERT INTO github_owner(github_id,login,owner_type)
            VALUES (?,?,'USER') RETURNING id
            """,
            Long.class,
            8_807_000L + round,
            "it07-" + round);
    long repository =
        jdbc.queryForObject(
            """
            INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled)
            VALUES (?,?,'repo',?,'PUBLIC',true) RETURNING id
            """,
            Long.class,
            8_907_000L + round,
            owner,
            "it07/repo-" + round);
    UUID requestId = UUID.randomUUID();
    long request =
        jdbc.queryForObject(
            """
            INSERT INTO collection_request(public_id,repository_id,trigger_type,business_date,state)
            VALUES (?,?,'MANUAL','2026-12-15','ACTIVE') RETURNING id
            """,
            Long.class,
            requestId,
            repository);
    UUID jobId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    long taskId =
        jdbc.queryForObject(
            """
            INSERT INTO collection_task(public_id,request_id,repository_id,task_type,target_key,
              parameters,configuration_snapshot,configuration_revision,current_attempt_id,state)
            VALUES (?,?,?,'STATS','repo','{}'::jsonb,'{}'::jsonb,1,?,'READY') RETURNING id
            """,
            Long.class,
            jobId,
            request,
            repository,
            attemptId);
    long failedNode =
        jdbc.queryForObject(
            """
            INSERT INTO collector_node(node_key,pool,endpoint,enabled)
            VALUES ('it07a','default','http://127.0.0.1:18081',true) RETURNING id
            """,
            Long.class);
    jdbc.update(
        """
        INSERT INTO collector_node(node_key,pool,endpoint,enabled)
        VALUES ('it07b','default','https://it07-b.example',true)
        """);
    jdbc.update(
        """
        INSERT INTO collection_attempt(public_id,task_id,attempt_no,node_id,state,status_failures,collector_job_id,assigned_at)
        VALUES (?,?,1,?,'ASSIGNED',2,?,clock_timestamp()-interval '10 minutes')
        """,
        attemptId,
        taskId,
        failedNode,
        attemptId);
    Instant deadline = Instant.now().plus(Duration.ofHours(2));
    String payload =
        json.writeValueAsString(
            new JobRequest(
                2,
                requestId,
                jobId,
                attemptId,
                TaskType.STATS,
                new RepositoryTarget("8907000", "it07", "repo"),
                LocalDate.of(2026, 12, 15),
                1,
                Parameters.repository(),
                "rgm-results",
                deadline));
    long dispatchId =
        jdbc.queryForObject(
            """
            INSERT INTO collector_dispatch(attempt_id,endpoint,payload,deadline_at,state,generation,locked_by,locked_until)
            VALUES (?,'http://127.0.0.1:18081',?::jsonb,?,'SENDING',1,'it07-sender',clock_timestamp()+interval '30 seconds')
            RETURNING id
            """,
            Long.class,
            attemptId,
            payload,
            Timestamp.from(deadline));
    jdbc.update(
        """
        INSERT INTO collector_node_health(node_key,state,consecutive_failures,next_check_at)
        VALUES ('it07a','DOWN',2,clock_timestamp()-interval '1 minute')
        """);
    jdbc.update(
        """
        INSERT INTO collector_node_health(node_key,state,consecutive_failures,last_success_at,next_check_at)
        VALUES ('it07b','UP',0,clock_timestamp(),clock_timestamp()+interval '1 hour')
        """);
    return new Seeded(requestId, jobId, attemptId, taskId, dispatchId, payload, deadline);
  }

  private DispatchClaim claim(Seeded seeded) {
    return new DispatchClaim(
        seeded.dispatchId(),
        "it07-sender",
        1,
        "it07a",
        "http://127.0.0.1:18081",
        seeded.payload(),
        seeded.requestId(),
        seeded.jobId(),
        seeded.attemptId(),
        seeded.deadline(),
        1);
  }

  private int failures(UUID attemptId) {
    return jdbc.queryForObject(
        "SELECT status_failures FROM collection_attempt WHERE public_id=?",
        Integer.class,
        attemptId);
  }

  private int nodeFailures(String nodeKey) {
    return jdbc.queryForObject(
        "SELECT consecutive_failures FROM collector_node_health WHERE node_key=?",
        Integer.class,
        nodeKey);
  }

  private String attemptState(UUID attemptId) {
    return jdbc.queryForObject(
        "SELECT state FROM collection_attempt WHERE public_id=?", String.class, attemptId);
  }

  private String dispatchState(UUID attemptId) {
    return jdbc.queryForObject(
        "SELECT state FROM collector_dispatch WHERE attempt_id=?", String.class, attemptId);
  }

  private UUID currentAttempt(UUID jobId) {
    return jdbc.queryForObject(
        "SELECT current_attempt_id FROM collection_task WHERE public_id=?", UUID.class, jobId);
  }

  private long assignedAttempts(long taskId) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM collection_attempt WHERE task_id=? AND state='ASSIGNED'",
        Long.class,
        taskId);
  }

  private record Seeded(
      UUID requestId,
      UUID jobId,
      UUID attemptId,
      long taskId,
      long dispatchId,
      String payload,
      Instant deadline) {}
}
