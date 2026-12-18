package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import com.kholodilin.repogrowth.collection.model.DispatchSendResult;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@SuppressWarnings("unchecked")
class DispatchRepositoryTest {
  private static final UUID REQUEST = UUID.randomUUID();
  private static final UUID JOB = UUID.randomUUID();
  private static final UUID ATTEMPT = UUID.randomUUID();
  private static final Instant DEADLINE = Instant.parse("2026-06-01T12:30:00Z");
  JdbcTemplate jdbc;
  DispatchRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, org.springframework.transaction.support.TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    doAnswer(
            inv -> {
              inv.getArgument(0, java.util.function.Consumer.class)
                  .accept(new SimpleTransactionStatus());
              return null;
            })
        .when(tx)
        .executeWithoutResult(any());
    repo = new DispatchRepository(jdbc, tx, JsonMapper.builder().build());
  }

  @Test
  void claimFailedAndAcknowledge() throws Exception {
    assertThatThrownBy(() -> repo.claim(" ", Duration.ofSeconds(5)))
        .isInstanceOf(IllegalArgumentException.class);
    when(jdbc.queryForList(contains("SKIP LOCKED"), eq(Long.class))).thenReturn(List.of());
    assertThat(repo.claim("o", Duration.ofSeconds(5))).isEmpty();

    when(jdbc.queryForList(contains("SKIP LOCKED"), eq(Long.class))).thenReturn(List.of(9L));
    when(jdbc.update(contains("SENDING"), any(Object[].class))).thenReturn(1);
    String payload =
        "{\"requestId\":\""
            + REQUEST
            + "\",\"jobId\":\""
            + JOB
            + "\",\"attemptId\":\""
            + ATTEMPT
            + "\",\"deadlineAt\":\""
            + DEADLINE
            + "\"}";
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("generation")).thenReturn(1L);
    when(rs.getString("node_key")).thenReturn("n");
    when(rs.getString("endpoint")).thenReturn("http://n");
    when(rs.getString("payload")).thenReturn(payload);
    when(rs.getInt("send_count")).thenReturn(1);
    ArgumentCaptor<RowMapper<DispatchClaim>> cap = ArgumentCaptor.forClass(RowMapper.class);
    when(jdbc.queryForObject(contains("collector_node"), cap.capture(), eq(9L)))
        .thenAnswer(i -> cap.getValue().mapRow(rs, 0));
    assertThat(repo.claim("o", Duration.ofSeconds(5))).isPresent();

    ArgumentCaptor<String> claimSql = ArgumentCaptor.forClass(String.class);
    verify(jdbc, atLeastOnce()).queryForList(claimSql.capture(), eq(Long.class));
    assertThat(claimSql.getAllValues())
        .anySatisfy(sql ->
            assertThat(sql)
                .contains("collection_attempt")
                .contains("a.state<>'CANCELLED'")
                .contains("t.state<>'CANCELLED'")
                .contains("r.state<>'CANCELLED'")
                .contains("FOR UPDATE OF d SKIP LOCKED"));

    DispatchClaim claim =
        new DispatchClaim(1, "o", 1, "n", "http://n", "{}", REQUEST, JOB, ATTEMPT, DEADLINE, 1);
    when(jdbc.update(contains("RETRY"), any(Object[].class))).thenReturn(1);
    assertThat(repo.failed(claim, DispatchError.TRANSPORT, true, Duration.ofSeconds(1))).isTrue();
    when(jdbc.update(contains("send_count=GREATEST"), any(Object[].class))).thenReturn(1);
    assertThat(repo.failed(claim, DispatchError.HTTP_RETRY, true, Duration.ofSeconds(30), true))
        .isTrue();
    ArgumentCaptor<String> failedSql = ArgumentCaptor.forClass(String.class);
    verify(jdbc, atLeastOnce()).update(failedSql.capture(), any(Object[].class));
    assertThat(failedSql.getAllValues())
        .anySatisfy(sql -> assertThat(sql).contains("send_count=GREATEST(send_count-1,0)"));

    DispatchSendResult.Accepted accepted =
        new DispatchSendResult.Accepted(JOB, ATTEMPT, UUID.randomUUID(), Instant.EPOCH);
    when(jdbc.queryForList(contains("FOR UPDATE OF r"), eq(Long.class), eq(JOB)))
        .thenReturn(List.of(1L));
    when(jdbc.queryForList(contains("collection_task WHERE public_id"), eq(Long.class), eq(JOB)))
        .thenReturn(List.of(1L));
    when(jdbc.queryForList(
            contains("collector_dispatch WHERE id"), eq(Long.class), eq(1L), eq(1L), eq("o")))
        .thenReturn(List.of());
    assertThat(repo.acknowledge(claim, accepted)).isFalse();
  }

  @Test
  void expiredSendIsClaimedWhileTheDueQueueStaysNonEmpty() throws Exception {
    when(jdbc.queryForList(anyString(), eq(Long.class)))
        .thenAnswer(inv -> {
          String sql = inv.getArgument(0);
          if (sql.contains("state='SENDING'")) return List.of(7L);
          if (sql.contains("'READY'")) return List.of(9L);
          return List.of();
        });
    when(jdbc.update(contains("SET state='SENDING'"), any(Object[].class))).thenReturn(1);
    String payload =
        "{\"requestId\":\""
            + REQUEST
            + "\",\"jobId\":\""
            + JOB
            + "\",\"attemptId\":\""
            + ATTEMPT
            + "\",\"deadlineAt\":\""
            + DEADLINE
            + "\"}";
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("generation")).thenReturn(1L);
    when(rs.getString("node_key")).thenReturn("n");
    when(rs.getString("endpoint")).thenReturn("http://n");
    when(rs.getString("payload")).thenReturn(payload);
    when(rs.getInt("send_count")).thenReturn(1);
    when(jdbc.queryForObject(contains("collector_node"), any(RowMapper.class), anyLong()))
        .thenAnswer(inv -> {
          @SuppressWarnings("unchecked")
          RowMapper<DispatchClaim> mapper = inv.getArgument(1);
          return mapper.mapRow(rs, 0);
        });

    for (int i = 0; i < DispatchRepository.EXPIRED_SEND_EVERY; i++) {
      assertThat(repo.claim("owner", Duration.ofSeconds(5))).isPresent();
    }

    ArgumentCaptor<Object[]> updated = ArgumentCaptor.forClass(Object[].class);
    verify(jdbc, times(DispatchRepository.EXPIRED_SEND_EVERY))
        .update(contains("SET state='SENDING'"), updated.capture());
    assertThat(updated.getAllValues()).extracting(args -> args[2]).contains(7L, 9L);
  }

  @Test
  void expiredCloseUsesLatestTaskStatePerKey() {
    DispatchClaim claim =
        new DispatchClaim(1, "o", 1, "n", "http://n", "{}", REQUEST, JOB, ATTEMPT, DEADLINE, 1);
    when(jdbc.queryForList(contains("FOR UPDATE OF r"), eq(Long.class), eq(JOB)))
        .thenReturn(List.of(1L));
    when(jdbc.queryForList(contains("collection_task WHERE public_id"), eq(Long.class), eq(JOB)))
        .thenReturn(List.of(1L));
    when(jdbc.queryForList(
            contains("collector_dispatch WHERE id"), eq(Long.class), eq(1L), eq(1L), eq("o")))
        .thenReturn(List.of(1L));
    assertThat(repo.expired(claim)).isTrue();
    verify(jdbc)
        .update(
            argThat((String sql) ->
                sql.contains("DISTINCT ON (t.task_type, t.target_key)")
                    && sql.contains("latest.state='CANCELLED'")),
            eq(REQUEST));
  }
}
