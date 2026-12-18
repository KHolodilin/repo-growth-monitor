package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.model.LockedTaskAttemptRef;
import com.kholodilin.repogrowth.collection.model.ReconciliationAttemptRow;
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
class CollectorNodeMonitorJdbcRepositoryTest {

  private static final UUID JOB = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
  private static final UUID ATTEMPT = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
  private static final Instant DEADLINE = Instant.parse("2026-06-01T13:00:00Z");

  JdbcTemplate jdbc;
  CollectorNodeMonitorJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    repo = new CollectorNodeMonitorJdbcRepository(jdbc);
  }

  @Test
  void attemptsDueMapsDeadlineAtInstant() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getObject("public_id", UUID.class)).thenReturn(ATTEMPT);
    when(rs.getObject("job_id", UUID.class)).thenReturn(JOB);
    when(rs.getObject("collector_job_id", UUID.class)).thenReturn(ATTEMPT);
    when(rs.getString("node_key")).thenReturn("node-a");
    when(rs.getString("pool")).thenReturn("default");
    when(rs.getString("endpoint")).thenReturn("http://collector");
    when(rs.getTimestamp("deadline_at")).thenReturn(Timestamp.from(DEADLINE));
    when(rs.getString("last_collector_state")).thenReturn("RUNNING");
    when(rs.getString("dispatch_state")).thenReturn("ACKED");
    when(jdbc.query(contains("last_checked_at"), any(RowMapper.class), eq(30_000L), eq(5)))
        .thenAnswer(inv ->
            List.of(((RowMapper<ReconciliationAttemptRow>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.attemptsDue(30_000L, 5))
        .containsExactly(
            new ReconciliationAttemptRow(
                ATTEMPT,
                JOB,
                ATTEMPT,
                "node-a",
                "default",
                "http://collector",
                DEADLINE,
                "RUNNING",
                "ACKED"));
  }

  @Test
  void lockTaskMapsTypedRef() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(4L);
    when(rs.getObject("current_attempt_id", UUID.class)).thenReturn(ATTEMPT);
    when(rs.getString("state")).thenReturn("ACCEPTED");
    when(jdbc.query(contains("current_attempt_id,state"), any(RowMapper.class), eq(JOB)))
        .thenAnswer(
            inv -> List.of(((RowMapper<LockedTaskAttemptRef>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.lockTask(JOB))
        .containsExactly(new LockedTaskAttemptRef(4L, ATTEMPT, "ACCEPTED"));
  }
}
