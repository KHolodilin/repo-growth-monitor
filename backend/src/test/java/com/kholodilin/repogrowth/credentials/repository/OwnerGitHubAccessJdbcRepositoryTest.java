package com.kholodilin.repogrowth.credentials.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository.AccessCheckRow;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class OwnerGitHubAccessJdbcRepositoryTest {

  JdbcTemplate jdbc;
  OwnerGitHubAccessJdbcRepository repo;
  AccessCheckRow sample;
  Instant now = Instant.parse("2026-12-03T12:00:00Z");

  @BeforeEach
  void setUp() throws Exception {
    jdbc = mock(JdbcTemplate.class);
    repo = new OwnerGitHubAccessJdbcRepository(jdbc);
    ResultSet rs = mock(ResultSet.class);
    UUID id = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    UUID taskId = UUID.fromString("11111111-2222-3333-4444-555555555555");
    when(rs.getObject("id", UUID.class)).thenReturn(id);
    when(rs.getLong("owner_id")).thenReturn(10L);
    when(rs.getString("credential_ref")).thenReturn("owner-10");
    when(rs.getLong("credential_version")).thenReturn(1L);
    when(rs.getString("state")).thenReturn("PENDING");
    when(rs.getString("result_code")).thenReturn(null);
    when(rs.getString("summary")).thenReturn(null);
    when(rs.getObject("collection_task_id", UUID.class)).thenReturn(taskId);
    when(rs.getTimestamp("checked_at")).thenReturn(Timestamp.from(now));
    when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(now));
    when(rs.getTimestamp("updated_at")).thenReturn(Timestamp.from(now));
    sample =
        new AccessCheckRow(
            id, 10L, "owner-10", 1L, "PENDING", null, null, taskId, now, now, now);

    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
        .thenAnswer(
            invocation -> {
              RowMapper<?> mapper = invocation.getArgument(1);
              return List.of(mapper.mapRow(rs, 0));
            });
  }

  @Test
  void insertUpdateAndMarkCheckingHitJdbc() {
    repo.insert(sample);
    verify(jdbc)
        .update(
            anyString(),
            eq(sample.id()),
            eq(10L),
            eq("owner-10"),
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
        .update(
            anyString(),
            eq("SUCCESS"),
            eq("SUCCESS"),
            eq("ok"),
            any(),
            eq(sample.id()));

    repo.updateResult(sample.id(), "UNAVAILABLE", "UNAVAILABLE", "gone", null);
    verify(jdbc)
        .update(
            anyString(),
            eq("UNAVAILABLE"),
            eq("UNAVAILABLE"),
            eq("gone"),
            eq(null),
            eq(sample.id()));

    repo.markChecking(sample.id());
    verify(jdbc).update(anyString(), eq(sample.id()));

    AccessCheckRow withoutChecked =
        new AccessCheckRow(
            sample.id(), 10L, "owner-10", 1L, "PENDING", null, null, null, null, now, now);
    repo.insert(withoutChecked);
    verify(jdbc)
        .update(
            anyString(),
            eq(sample.id()),
            eq(10L),
            eq("owner-10"),
            eq(1L),
            eq("PENDING"),
            eq(null),
            eq(null),
            eq(null),
            eq(null),
            any(),
            any());
  }

  @Test
  @SuppressWarnings("unchecked")
  void findersReturnMappedRowsOrEmpty() {
    assertThat(repo.findById(sample.id())).contains(sample);
    assertThat(repo.findByIdForOwner(sample.id(), 10L)).contains(sample);
    assertThat(repo.findLatestForOwnerAndVersion(10L, 1L)).contains(sample);
    assertThat(repo.findLatestForOwner(10L)).contains(sample);
    assertThat(repo.findInFlightForOwnerAndVersion(10L, 1L)).contains(sample);
    assertThat(repo.findByCollectionTaskId(sample.collectionTaskId())).contains(sample);
    assertThat(repo.listRecentForOwner(10L, 5)).containsExactly(sample);

    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
    assertThat(repo.findById(UUID.randomUUID())).isEmpty();
    assertThat(repo.findByIdForOwner(UUID.randomUUID(), 10L)).isEmpty();
    assertThat(repo.findLatestForOwnerAndVersion(10L, 9L)).isEmpty();
    assertThat(repo.findLatestForOwner(99L)).isEmpty();
    assertThat(repo.findInFlightForOwnerAndVersion(10L, 9L)).isEmpty();
    assertThat(repo.findByCollectionTaskId(UUID.randomUUID())).isEmpty();
    assertThat(repo.listRecentForOwner(10L, 5)).isEmpty();
  }
}
