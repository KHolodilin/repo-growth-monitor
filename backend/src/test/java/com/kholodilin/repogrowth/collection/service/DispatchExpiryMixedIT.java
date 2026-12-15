package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT09-shaped: overdue READY/RETRY dispatches expire while a future-deadline READY neighbor remains.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.orchestration.allow-http=true",
      "rgm.orchestration.retry-delay=1ms",
      "rgm.orchestration.nodes[0].key=node-a",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://node-a.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].service-token=service-test-secret-012345678901234567"
    })
class DispatchExpiryMixedIT extends AbstractPostgresTest {

  @Autowired JdbcTemplate jdbc;
  @Autowired CollectorDispatcher dispatcher;
  @Autowired tools.jackson.databind.json.JsonMapper json;

  @BeforeEach
  void seed() {
    jdbc.execute(
        "TRUNCATE collector_dispatch,collection_attempt,collection_task,collection_request,collector_node RESTART IDENTITY");
    long nodeId =
        jdbc.queryForObject(
            "INSERT INTO collector_node(node_key,pool,endpoint,enabled) VALUES ('node-a','default','https://node-a.example',true) RETURNING id",
            Long.class);
    long owner =
        jdbc.queryForObject(
            "INSERT INTO github_owner(github_id,login,owner_type) VALUES (909009,'exp-it-mixed','USER') RETURNING id",
            Long.class);
    long repositoryId =
        jdbc.queryForObject(
            "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled) VALUES (909010,?,'r','exp-it-mixed/r','PUBLIC',true) RETURNING id",
            Long.class,
            owner);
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
    for (int i = 0; i < 8; i++) {
      UUID taskId = UUID.randomUUID();
      UUID attemptId = UUID.randomUUID();
      long taskPk =
          jdbc.queryForObject(
              """
              INSERT INTO collection_task(public_id,request_id,repository_id,task_type,target_key,parameters,configuration_snapshot,configuration_revision,current_attempt_id,state)
              VALUES (?,?,?,'STATS',?,'{}'::jsonb,'{}'::jsonb,1,?,'READY') RETURNING id
              """,
              Long.class,
              taskId,
              requestId,
              repositoryId,
              "target-" + i,
              attemptId);
      jdbc.update(
          "INSERT INTO collection_attempt(public_id,task_id,attempt_no,node_id,state) VALUES (?,?,1,?,'ASSIGNED')",
          attemptId,
          taskPk,
          nodeId);
      Instant deadline =
          i == 7 ? Instant.now().plusSeconds(3600) : Instant.now().minusSeconds(60);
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
          INSERT INTO collector_dispatch(attempt_id,endpoint,payload,deadline_at,state,next_attempt_at)
          VALUES (?,?,?::jsonb,?, ?, clock_timestamp())
          """,
          attemptId,
          "https://node-a.example",
          payload,
          Timestamp.from(deadline),
          i == 7 ? "READY" : "RETRY");
    }
  }

  @Test
  void closesExpiredMixAndLeavesFutureReadyNeighbor() {
    for (int i = 0; i < 12; i++) {
      dispatcher.dispatchOne();
    }
    long expired =
        jdbc.queryForObject(
            "SELECT count(*) FROM collector_dispatch WHERE state='EXPIRED'", Long.class);
    long total =
        jdbc.queryForObject("SELECT count(*) FROM collector_dispatch", Long.class);
    assertThat(expired).isGreaterThanOrEqualTo(7);
    assertThat(expired).isLessThan(total);
  }
}