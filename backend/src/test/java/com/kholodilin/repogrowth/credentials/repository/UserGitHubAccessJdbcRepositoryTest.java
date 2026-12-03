package com.kholodilin.repogrowth.credentials.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.credentials.repository.UserGitHubAccessJdbcRepository.AccessCheckRow;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class UserGitHubAccessJdbcRepositoryTest {

  JdbcTemplate jdbc;
  UserGitHubAccessJdbcRepository repo;
  AccessCheckRow sample;
  Instant now = Instant.parse("2026-12-03T12:00:00Z");

  @BeforeEach
  void setUp() throws Exception {
    jdbc = mock(JdbcTemplate.class);
    repo = new UserGitHubAccessJdbcRepository(jdbc);
    ResultSet rs = mock(ResultSet.class);
    UUID id = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    UUID taskId = UUID.fromString("11111111-2222-3333-4444-555555555555");
    when(rs.getObject("id", UUID.class)).thenReturn(id);
    when(rs.getLong("user_id")).thenReturn(42L);
    when(rs.getString("credential_ref")).thenReturn("user-42");
    when(rs.getLong("credential_version")).thenReturn(1L);
    when(rs.getString("state")).thenReturn("PENDING");
    when(rs.getString("result_code")).thenReturn(null);
    when(rs.getString("summary")).thenReturn(null);
    when(rs.getObject("collection_task_id", UUID.class)).thenReturn(taskId);
    when(rs.getTimestamp("checked_at")).thenReturn(Timestamp.from(now));
    when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(now));
    when(rs.getTimestamp("updated_at")).thenReturn(Timestamp.from(now));
    sample =
        new AccessCheckRow(id, 42L, "user-42", 1L, "PENDING", null, null, taskId, now, now, now);

    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
        .thenAnswer(
            invocation -> {
              RowMapper<?> mapper = invocation.getArgument(1);
              return List.of(mapper.mapRow(rs, 0));
            });
  }

  @Test
  void insertAndUpdateResultHitJdbc() {
    repo.insert(sample);
    verify(jdbc)
        .update(
            anyString(),
            eq(sample.id()),
            eq(42L),
            eq("user-42"),
            eq(1L),
            eq("PENDING"),
            eq(null),
            eq(null),
            eq(sample.collectionTaskId()),
            any(),
            any(),
            any());

    repo.updateResult(sample.id(), "SUCCESS", "SUCCESS", "ok", now);
    verify(jdbc)
        .update(anyString(), eq("SUCCESS"), eq("SUCCESS"), eq("ok"), any(), eq(sample.id()));

    repo.updateResult(sample.id(), "UNAVAILABLE", "UNAVAILABLE", "gone", null);
    verify(jdbc)
        .update(
            anyString(),
            eq("UNAVAILABLE"),
            eq("UNAVAILABLE"),
            eq("gone"),
            eq(null),
            eq(sample.id()));
  }

  @Test
  @SuppressWarnings("unchecked")
  void findersReturnMappedRowsOrEmpty() {
    assertThat(repo.findById(sample.id())).contains(sample);
    assertThat(repo.findByIdForUser(sample.id(), 42L)).contains(sample);
    assertThat(repo.findLatestForUserAndVersion(42L, 1L)).contains(sample);
    assertThat(repo.findInFlightForUserAndVersion(42L, 1L)).contains(sample);
    assertThat(repo.findByCollectionTaskId(sample.collectionTaskId())).contains(sample);
    assertThat(repo.listRecentForUser(42L, 5)).containsExactly(sample);

    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
    assertThat(repo.findById(UUID.randomUUID())).isEmpty();
    assertThat(repo.findByIdForUser(UUID.randomUUID(), 42L)).isEmpty();
    assertThat(repo.findLatestForUserAndVersion(42L, 9L)).isEmpty();
    assertThat(repo.findInFlightForUserAndVersion(42L, 9L)).isEmpty();
    assertThat(repo.findByCollectionTaskId(UUID.randomUUID())).isEmpty();
    assertThat(repo.listRecentForUser(42L, 5)).isEmpty();
  }
}
