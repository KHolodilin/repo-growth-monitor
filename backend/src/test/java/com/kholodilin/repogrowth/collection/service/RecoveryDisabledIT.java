package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeClient;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT01-shaped (recovery off): remote monitor/reconciler beans are absent; dispatch expiry still
 * closes overdue assignments without recovery ticks.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.allow-http=true",
      "rgm.orchestration.recovery.enabled=false",
      "rgm.orchestration.retry-delay=1ms",
      "rgm.orchestration.nodes[0].key=node-a",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://node-a.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].service-token=service-test-secret-012345678901234567",
      "rgm.orchestration.nodes[0].resolve-token=resolve-test-secret-012345678901234567"
    })
class RecoveryDisabledIT extends AbstractPostgresTest {

  @Autowired ApplicationContext context;
  @Autowired JdbcTemplate jdbc;
  @Autowired CollectorDispatcher dispatcher;
  @Autowired tools.jackson.databind.json.JsonMapper json;

  long repositoryId;

  @BeforeEach
  void seed() {
    jdbc.execute(
        "TRUNCATE collector_dispatch,collection_attempt,collection_task,collection_request,collector_node RESTART IDENTITY");
    long suffix = System.nanoTime() % 1_000_000_000L;
    long ownerGithubId = 800_000_000L + suffix;
    long repoGithubId = ownerGithubId + 1;
    long owner =
        jdbc.queryForObject(
            "INSERT INTO github_owner(github_id,login,owner_type) VALUES (?,?,'USER') RETURNING id",
            Long.class,
            ownerGithubId,
            "it01-off-" + suffix);
    repositoryId =
        jdbc.queryForObject(
            "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled) VALUES (?,?,'r',?,'PUBLIC',true) RETURNING id",
            Long.class,
            repoGithubId,
            owner,
            "it01-off-" + suffix + "/r");
    jdbc.update(
        "INSERT INTO collector_node(node_key,pool,endpoint,enabled) VALUES ('node-a','default','https://node-a.example',true)");
  }

  @Test
  void recoveryOffOmitsRemoteMonitorBeans() {
    assertThat(context.getBeanNamesForType(CollectorNodeMonitor.class)).isEmpty();
    assertThat(context.getBeanNamesForType(CollectorAttemptReconciler.class)).isEmpty();
    assertThat(context.getBeanNamesForType(CollectorNodeClient.class)).isEmpty();
  }

  @Test
  void deadlinedDispatchExpiresWithoutRecoveryScheduler() {
    long nodeId =
        jdbc.queryForObject("SELECT id FROM collector_node WHERE node_key='node-a'", Long.class);
    long requestId =
        jdbc.queryForObject(
            """
            INSERT INTO collection_request(public_id,repository_id,trigger_type,business_date,state)
            VALUES (?,?,'MANUAL','2026-12-15','ACTIVE') RETURNING id
            """,
            Long.class,
            UUID.randomUUID(),
            repositoryId);
    UUID requestPublicId =
        jdbc.queryForObject(
            "SELECT public_id FROM collection_request WHERE id=?", UUID.class, requestId);
    UUID taskId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    long taskPk =
        jdbc.queryForObject(
            """
            INSERT INTO collection_task(public_id,request_id,repository_id,task_type,target_key,parameters,configuration_snapshot,configuration_revision,current_attempt_id,state)
            VALUES (?,?,?,'STATS','repo','{}'::jsonb,'{}'::jsonb,1,?,'READY') RETURNING id
            """,
            Long.class,
            taskId,
            requestId,
            repositoryId,
            attemptId);
    jdbc.update(
        "INSERT INTO collection_attempt(public_id,task_id,attempt_no,node_id) VALUES (?,?,1,?)",
        attemptId,
        taskPk,
        nodeId);
    Instant deadline = Instant.now().minusSeconds(120);
    String payload =
        json.writeValueAsString(
            new JobRequest(
                2,
                requestPublicId,
                taskId,
                attemptId,
                TaskType.STATS,
                new RepositoryTarget("1", "o", "r"),
                LocalDate.parse("2026-12-15"),
                1L,
                Parameters.repository(),
                "rgm-results",
                deadline));
    jdbc.update(
        """
        INSERT INTO collector_dispatch(attempt_id,endpoint,payload,deadline_at)
        VALUES (?,'https://node-a.example',?::jsonb,?)
        """,
        attemptId,
        payload,
        Timestamp.from(deadline));
    dispatcher.dispatchOne();
    assertThat(
            jdbc.queryForObject("SELECT state FROM collector_dispatch LIMIT 1", String.class))
        .isEqualTo("EXPIRED");
  }
}