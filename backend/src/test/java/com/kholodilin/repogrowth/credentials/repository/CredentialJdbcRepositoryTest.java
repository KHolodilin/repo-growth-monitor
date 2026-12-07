package com.kholodilin.repogrowth.credentials.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.credentials.model.CredentialLeaseRow;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

@SuppressWarnings("unchecked")
class CredentialJdbcRepositoryTest {
  private static final Instant EXPIRES = Instant.parse("2026-06-01T12:00:00Z");
  JdbcTemplate jdbc;
  CredentialJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    repo = new CredentialJdbcRepository(jdbc);
    doReturn(1).when(jdbc).update(anyString(), any(Object[].class));
  }

  @Test
  void coversQueriesUpdatesAndLeaseMapper() throws Exception {
    when(jdbc.queryForList(contains("LIMIT 1"))).thenReturn(List.of(Map.of("x", 1)), List.of());
    assertThat(repo.hasActiveCredential()).isTrue();
    assertThat(repo.hasActiveCredential()).isFalse();
    when(jdbc.queryForList(contains("LIMIT 1"))).thenThrow(new DataRetrievalFailureException("x"));
    assertThat(repo.hasActiveCredential()).isFalse();

    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", 5L);
    when(jdbc.queryForList(contains("c.owner_id=?"), eq(3L))).thenReturn(List.of(row), List.of());
    assertThat(repo.activeOwnerCredential(3L)).contains(row);
    assertThat(repo.activeOwnerCredential(3L)).isEmpty();

    when(jdbc.queryForList(contains("user_id FROM github_credential"), eq(Long.class), eq("ref")))
        .thenReturn(List.of(9L));
    assertThat(repo.userIdForCredentialRef("ref")).contains(9L);

    when(jdbc.queryForList(contains("repository WHERE owner_id"), eq(Long.class), eq(2L)))
        .thenReturn(List.of(1L));
    assertThat(repo.repositoryIdsForOwner(2L)).containsExactly(1L);

    when(jdbc.update(contains("revoked=true"), eq("ref"))).thenReturn(1);
    assertThat(repo.revokeByRef("ref")).isTrue();

    when(jdbc.update(anyString(), any(Object[].class))).thenReturn(2, 3, 4);
    assertThat(repo.cancelActiveRequestsForCredentialRef("r")).isEqualTo(2);

    UUID taskId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    when(jdbc.queryForList(anyString(), eq(Long.class), eq(taskId))).thenReturn(List.of(1L));
    repo.shareLockCollectionRequestForTask(taskId);

    ResultSet rs = mock(ResultSet.class);
    when(rs.getObject("authorization_context", UUID.class)).thenReturn(UUID.randomUUID());
    when(rs.getString("ref")).thenReturn("ref");
    when(rs.getString("quota_identity")).thenReturn("gh");
    when(rs.getLong("current_version")).thenReturn(1L);
    when(rs.getString("key_id")).thenReturn("k");
    when(rs.getObject("nonce")).thenReturn(new byte[] {1});
    when(rs.getObject("ciphertext")).thenReturn(new byte[] {2});
    when(rs.getTimestamp("expires_at")).thenReturn(Timestamp.from(EXPIRES));
    when(rs.getTimestamp("deadline_at")).thenReturn(Timestamp.from(EXPIRES));
    when(jdbc.query(anyString(), any(RowMapper.class), eq(taskId), eq(attemptId), eq("node")))
        .thenAnswer(
            inv -> List.of(((RowMapper<CredentialLeaseRow>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.resolveLeaseRows(taskId, attemptId, "node")).hasSize(1);

    var encrypted = new EncryptedCredential("k", new byte[] {1}, new byte[] {2});
    repo.insertCredentialVersion(1, 1, encrypted, null);
    repo.ensureCredentialRow("ref");
    verify(jdbc, atLeastOnce()).update(anyString(), any(Object[].class));
  }
}
