package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.model.CollectorResultReceiptRow;
import com.kholodilin.repogrowth.collection.model.IngestionCollectionTaskRow;
import com.kholodilin.repogrowth.collection.model.LockedAttemptDispatch;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

@SuppressWarnings("unchecked")
class CollectorResultIngestionJdbcRepositoryTest {

  private static final UUID JOB = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
  private static final UUID ATTEMPT = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

  JdbcTemplate jdbc;
  CollectorResultIngestionJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    repo = new CollectorResultIngestionJdbcRepository(jdbc);
  }

  @Test
  void lockTaskMapsTypedRow() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(7L);
    when(rs.getLong("request_id")).thenReturn(3L);
    when(rs.getObject("public_id", UUID.class)).thenReturn(JOB);
    when(rs.getObject("repository_id")).thenReturn(42L);
    when(rs.getObject("current_attempt_id", UUID.class)).thenReturn(ATTEMPT);
    when(rs.getString("state")).thenReturn("RUNNING");
    when(rs.getString("target_key")).thenReturn("query:1");
    when(rs.getObject("configuration_snapshot")).thenReturn("{}");
    when(jdbc.query(contains("FROM collection_task"), any(RowMapper.class), eq(JOB)))
        .thenAnswer(inv ->
            List.of(((RowMapper<IngestionCollectionTaskRow>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.lockTask(JOB))
        .containsExactly(
            new IngestionCollectionTaskRow(7L, 3L, JOB, 42L, ATTEMPT, "RUNNING", "query:1", "{}"));
  }

  @Test
  void lockAttemptAndReceiptsMapTypedRows() throws Exception {
    ResultSet attemptRs = mock(ResultSet.class);
    when(attemptRs.getObject("public_id", UUID.class)).thenReturn(ATTEMPT);
    when(attemptRs.getLong("node_id")).thenReturn(5L);
    when(attemptRs.getString("node_key")).thenReturn("node-a");
    when(attemptRs.getObject("collector_job_id", UUID.class)).thenReturn(JOB);
    when(attemptRs.getObject("payload")).thenReturn("{\"k\":1}");
    when(jdbc.query(contains("collector_dispatch"), any(RowMapper.class), eq(ATTEMPT), eq(9L)))
        .thenAnswer(inv ->
            List.of(((RowMapper<LockedAttemptDispatch>) inv.getArgument(1)).mapRow(attemptRs, 0)));

    assertThat(repo.lockAttempt(ATTEMPT, 9L))
        .containsExactly(new LockedAttemptDispatch(ATTEMPT, 5L, "node-a", JOB, "{\"k\":1}"));

    ResultSet receiptRs = mock(ResultSet.class);
    UUID event = UUID.randomUUID();
    when(receiptRs.getObject("event_id", UUID.class)).thenReturn(event);
    when(receiptRs.getObject("attempt_id", UUID.class)).thenReturn(ATTEMPT);
    when(receiptRs.getString("payload_hash")).thenReturn("hash");
    when(receiptRs.getString("outcome")).thenReturn("APPLIED");
    when(jdbc.query(
            contains("collector_result_receipt"), any(RowMapper.class), any(), any(), any()))
        .thenAnswer(inv ->
            List.of(
                ((RowMapper<CollectorResultReceiptRow>) inv.getArgument(1)).mapRow(receiptRs, 0)));

    assertThat(repo.lockReceipts(ATTEMPT, event, UUID.randomUUID()))
        .containsExactly(new CollectorResultReceiptRow(event, ATTEMPT, "hash", "APPLIED"));
  }

  @Test
  void completeRequestIfIdleUsesLatestTaskStatePerKey() {
    repo.completeRequestIfIdle(3L);
    verify(jdbc)
        .update(
            argThat((String sql) ->
                sql.contains("DISTINCT ON (t.task_type, t.target_key)")
                    && sql.contains("latest.state='FAILED'")
                    && sql.contains("latest.state='CANCELLED'")
                    && !sql.contains("t.state='FAILED') THEN")),
            eq(3L));
  }
}
