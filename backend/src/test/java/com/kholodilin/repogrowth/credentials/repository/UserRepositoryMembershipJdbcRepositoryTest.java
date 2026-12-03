package com.kholodilin.repogrowth.credentials.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.credentials.repository.UserRepositoryMembershipJdbcRepository.MembershipRow;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class UserRepositoryMembershipJdbcRepositoryTest {

  JdbcTemplate jdbc;
  UserRepositoryMembershipJdbcRepository repo;
  MembershipRow sample;
  Instant now = Instant.parse("2026-12-03T12:00:00Z");

  @BeforeEach
  void setUp() throws Exception {
    jdbc = mock(JdbcTemplate.class);
    repo = new UserRepositoryMembershipJdbcRepository(jdbc);
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("user_id")).thenReturn(7L);
    when(rs.getLong("repository_id")).thenReturn(55L);
    when(rs.getBoolean("tracking_enabled")).thenReturn(true);
    when(rs.getString("credential_ref")).thenReturn("user-7");
    when(rs.getBoolean("account_accessible")).thenReturn(true);
    when(rs.getTimestamp("discovered_at")).thenReturn(Timestamp.from(now));
    when(rs.getTimestamp("updated_at")).thenReturn(Timestamp.from(now));
    sample = new MembershipRow(7L, 55L, true, "user-7", true, now, now);

    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
        .thenAnswer(
            invocation -> {
              RowMapper<?> mapper = invocation.getArgument(1);
              return List.of(mapper.mapRow(rs, 0));
            });
  }

  @Test
  void upsertFindListCountAndTracking() {
    repo.upsertDiscovered(7L, 55L, "user-7", true);
    verify(jdbc)
        .update(
            anyString(),
            eq(7L),
            eq(55L),
            eq("user-7"),
            eq(true),
            any(Timestamp.class),
            any(Timestamp.class));

    assertThat(repo.find(7L, 55L)).contains(sample);
    assertThat(repo.listForUser(7L)).containsExactly(sample);
    assertThat(repo.listTrackedForUser(7L)).containsExactly(sample);

    when(jdbc.queryForObject(anyString(), eq(Long.class), eq(7L))).thenReturn(2L);
    assertThat(repo.countTracked(7L)).isEqualTo(2);
    when(jdbc.queryForObject(anyString(), eq(Long.class), eq(7L))).thenReturn(null);
    assertThat(repo.countTracked(7L)).isEqualTo(0);

    when(jdbc.update(anyString(), eq(false), eq("user-7"), eq(7L), eq(55L))).thenReturn(1);
    assertThat(repo.setTracking(7L, 55L, false, "user-7")).isTrue();
    when(jdbc.update(anyString(), eq(true), eq(null), eq(7L), eq(55L))).thenReturn(0);
    assertThat(repo.setTracking(7L, 55L, true, null)).isFalse();

    when(jdbc.queryForList(anyString(), eq(Long.class), eq(7L))).thenReturn(List.of(55L, 56L));
    assertThat(repo.trackedRepositoryIds(7L)).containsExactly(55L, 56L);

    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
    assertThat(repo.find(7L, 99L)).isEmpty();
    assertThat(repo.listForUser(7L)).isEmpty();
    assertThat(repo.listTrackedForUser(7L)).isEmpty();
  }
}
