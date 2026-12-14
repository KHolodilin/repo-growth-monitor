package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.model.RecoveryActiveTaskRow;
import com.kholodilin.repogrowth.collection.model.RecoveryAttemptDispatchRow;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

@SuppressWarnings("unchecked")
class AssignmentRecoveryJdbcRepositoryTest {

  private static final UUID JOB = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
  private static final UUID ATTEMPT = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
  private static final Instant ASSIGNED = Instant.parse("2026-06-01T10:00:00Z");

  JdbcTemplate jdbc;
  AssignmentRecoveryJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    repo = new AssignmentRecoveryJdbcRepository(jdbc);
  }

  @Test
  void lockActiveTaskMapsTypedRow() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(9L);
    when(rs.getLong("request_id")).thenReturn(2L);
    when(rs.getObject("current_attempt_id", UUID.class)).thenReturn(ATTEMPT);
    when(rs.getString("state")).thenReturn("RUNNING");
    when(rs.getObject("repository_id")).thenReturn(42L);
    UUID context = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");
    when(rs.getObject("authorization_context", UUID.class)).thenReturn(context);
    when(jdbc.query(contains("r.state='ACTIVE'"), any(RowMapper.class), eq(JOB)))
        .thenAnswer(
            inv -> List.of(((RowMapper<RecoveryActiveTaskRow>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.lockActiveTask(JOB))
        .containsExactly(new RecoveryActiveTaskRow(9L, 2L, ATTEMPT, "RUNNING", 42L, context));
  }

  @Test
  void lockAttemptDispatchMapsAssignedAtInstant() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getString("state")).thenReturn("ASSIGNED");
    when(rs.getTimestamp("assigned_at")).thenReturn(Timestamp.from(ASSIGNED));
    when(rs.getInt("attempt_no")).thenReturn(2);
    when(rs.getString("pool")).thenReturn("default");
    when(rs.getString("node_key")).thenReturn("node-a");
    when(rs.getObject("payload")).thenReturn("{}");
    when(jdbc.query(contains("collector_dispatch"), any(RowMapper.class), eq(ATTEMPT)))
        .thenAnswer(inv ->
            List.of(((RowMapper<RecoveryAttemptDispatchRow>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.lockAttemptDispatch(ATTEMPT))
        .isEqualTo(
            new RecoveryAttemptDispatchRow("ASSIGNED", ASSIGNED, 2, "default", "node-a", "{}"));
  }

  @Test
  void failRequestIfIdleUsesLatestTaskStatePerKey() {
    repo.failRequestIfIdle(2L);
    verify(jdbc)
        .update(
            argThat((String sql) ->
                sql.contains("DISTINCT ON (t.task_type, t.target_key)")
                    && sql.contains("latest.state='FAILED'")
                    && !sql.contains("SET state='FAILED'")),
            eq(2L));
  }

  @Test
  void setTaskAuthorizationWritesTheCurrentBinding() {
    UUID context = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    repo.setTaskAuthorization(context, "github-main", 55L);
    verify(jdbc).update(contains("authorization_context"), eq(context), eq("github-main"), eq(55L));
  }
}
