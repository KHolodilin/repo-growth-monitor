package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT12 — both hang-repair SQL branches run on the real schema. Deadline lives on
 * collector_dispatch. Dry-run does not write. A request restored before apply is kept. A second
 * apply does not touch healthy or already repaired rows.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.allow-http=true",
      "rgm.orchestration.recovery.enabled=false",
      "rgm.orchestration.nodes[0].key=hang-it",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://hang-it.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].service-token=service-test-secret-012345678901234567",
      "rgm.orchestration.nodes[0].resolve-token=resolve-test-secret-012345678901234567"
    })
class CollectionHangRepairIT extends AbstractPostgresTest {

  @Autowired JdbcTemplate jdbc;
  @Autowired CollectionHangRepairService repair;

  private long nodeId;
  private int seq;

  @BeforeEach
  void clean() {
    jdbc.update("DELETE FROM collector_dispatch WHERE endpoint='https://hang-it.example'");
    jdbc.update(
        """
        DELETE FROM collection_attempt WHERE node_id IN
        (SELECT id FROM collector_node WHERE node_key='hang-it')
        """);
    jdbc.update(
        """
        DELETE FROM collection_task WHERE repository_id IN
        (SELECT id FROM repository WHERE full_name LIKE 'hang-it/%')
        """);
    jdbc.update(
        """
        DELETE FROM collection_request WHERE repository_id IN
        (SELECT id FROM repository WHERE full_name LIKE 'hang-it/%')
        """);
    jdbc.update("DELETE FROM repository WHERE full_name LIKE 'hang-it/%'");
    jdbc.update("DELETE FROM github_owner WHERE login LIKE 'hang-it-%'");
    jdbc.update("DELETE FROM collector_node WHERE node_key='hang-it'");
    nodeId =
        jdbc.queryForObject(
            """
            INSERT INTO collector_node(node_key,pool,endpoint,enabled)
            VALUES ('hang-it','default','https://hang-it.example',true) RETURNING id
            """,
            Long.class);
    seq = 0;
  }

  @Test
  void bothSqlBranchesSeeOnlyProvenOverdueDispatches() {
    UUID overdue = seed("overdue", Instant.now().minusSeconds(120));
    UUID missingDispatch = seed("missing", null);
    UUID healthy = seed("healthy", Instant.now().plusSeconds(3600));

    var listed =
        repair.dryRun(List.of(overdue, missingDispatch, healthy), Duration.ofMinutes(25), 10);
    assertThat(listed.get("dryRun")).isEqualTo(true);
    assertThat(listed.get("count")).isEqualTo(1);
    assertThat(state(overdue)).isEqualTo("ACTIVE");

    var scanned = repair.dryRun(null, Duration.ofMinutes(25), 50);
    assertThat(publicIds(scanned)).contains(overdue).doesNotContain(missingDispatch, healthy);
  }

  @Test
  void applyRechecksAndSecondApplyIsANoop() {
    UUID overdue = seed("apply-overdue", Instant.now().minusSeconds(120));
    UUID restored = seed("apply-restored", Instant.now().minusSeconds(120));
    UUID healthy = seed("apply-healthy", Instant.now().plusSeconds(3600));

    assertThat(repair.dryRun(List.of(overdue, restored), Duration.ofMinutes(25), 10).get("count"))
        .isEqualTo(2);
    jdbc.update(
        """
        UPDATE collector_dispatch SET deadline_at=? WHERE attempt_id IN
        (SELECT a.public_id FROM collection_attempt a
         JOIN collection_task t ON t.id=a.task_id
         JOIN collection_request r ON r.id=t.request_id
         WHERE r.public_id=?)
        """,
        Timestamp.from(Instant.now().plusSeconds(3600)),
        restored);

    var applied = repair.apply(null, Duration.ofMinutes(25), 50);
    assertThat(applied.get("dryRun")).isEqualTo(false);
    assertThat(applied.get("repaired")).isEqualTo(1);
    assertThat(state(overdue)).isEqualTo("CANCELLED");
    assertThat(state(restored)).isEqualTo("ACTIVE");
    assertThat(state(healthy)).isEqualTo("ACTIVE");

    var again = repair.apply(null, Duration.ofMinutes(25), 50);
    assertThat(again.get("repaired")).isEqualTo(0);
    assertThat(state(restored)).isEqualTo("ACTIVE");
    assertThat(state(healthy)).isEqualTo("ACTIVE");
  }

  private UUID seed(String name, Instant deadline) {
    seq++;
    long owner =
        jdbc.queryForObject(
            """
            INSERT INTO github_owner(github_id,login,owner_type)
            VALUES (?,'hang-it-','USER') RETURNING id
            """
                .replace("'hang-it-'", "'hang-it-" + name + "'"),
            Long.class,
            880_000L + seq);
    long repository =
        jdbc.queryForObject(
            """
            INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled)
            VALUES (?,?,?,?, 'PUBLIC', true) RETURNING id
            """,
            Long.class,
            890_000L + seq,
            owner,
            name,
            "hang-it/" + name);
    UUID publicId = UUID.randomUUID();
    long requestId =
        jdbc.queryForObject(
            """
            INSERT INTO collection_request(public_id,repository_id,trigger_type,business_date,state)
            VALUES (?,?,'MANUAL','2026-12-15','ACTIVE') RETURNING id
            """,
            Long.class,
            publicId,
            repository);
    UUID attemptId = UUID.randomUUID();
    long taskId =
        jdbc.queryForObject(
            """
            INSERT INTO collection_task(public_id,request_id,repository_id,task_type,target_key,
              parameters,configuration_snapshot,configuration_revision,current_attempt_id,state)
            VALUES (?,?,?,'STATS',?,'{}'::jsonb,'{}'::jsonb,1,?,'READY') RETURNING id
            """,
            Long.class,
            UUID.randomUUID(),
            requestId,
            repository,
            "target-" + name,
            attemptId);
    jdbc.update(
        """
        INSERT INTO collection_attempt(public_id,task_id,attempt_no,node_id,state)
        VALUES (?,?,1,?,'ASSIGNED')
        """,
        attemptId,
        taskId,
        nodeId);
    if (deadline != null) {
      jdbc.update(
          """
          INSERT INTO collector_dispatch(attempt_id,endpoint,payload,deadline_at,state,next_attempt_at)
          VALUES (?, 'https://hang-it.example', '{}'::jsonb, ?, 'READY', clock_timestamp())
          """,
          attemptId,
          Timestamp.from(deadline));
    }
    return publicId;
  }

  private String state(UUID publicId) {
    return jdbc.queryForObject(
        "SELECT state FROM collection_request WHERE public_id=?", String.class, publicId);
  }

  @SuppressWarnings("unchecked")
  private List<UUID> publicIds(java.util.Map<String, Object> report) {
    var rows = (List<java.util.Map<String, Object>>) report.get("candidates");
    return rows.stream().map(row -> (UUID) row.get("requestPublicId")).toList();
  }
}
