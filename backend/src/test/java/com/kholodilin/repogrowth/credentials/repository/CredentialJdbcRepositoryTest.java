package com.kholodilin.repogrowth.credentials.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.credentials.model.CredentialLeaseRow;
import com.kholodilin.repogrowth.credentials.model.CredentialLockHandle;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import com.kholodilin.repogrowth.credentials.model.LockedCredentialRow;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.RepositoryCredentialBinding;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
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

    OwnerCredentialMetadata ownerRow =
        new OwnerCredentialMetadata("owner-3", 3L, "n", null, 1L, false, null, null);
    when(jdbc.query(contains("c.owner_id=?"), any(RowMapper.class), eq(3L)))
        .thenReturn(List.of(ownerRow), List.of());
    assertThat(repo.activeOwnerCredential(3L)).contains(ownerRow);
    assertThat(repo.activeOwnerCredential(3L)).isEmpty();

    when(jdbc.queryForList(contains("user_id FROM github_credential"), eq(Long.class), eq("ref")))
        .thenReturn(List.of(9L));
    assertThat(repo.userIdForCredentialRef("ref")).contains(9L);

    when(jdbc.queryForList(contains("repository WHERE owner_id"), eq(Long.class), eq(2L)))
        .thenReturn(List.of(1L));
    assertThat(repo.repositoryIdsForOwner(2L)).containsExactly(1L);

    when(jdbc.update(contains("revoked=true"), eq("ref"))).thenReturn(1);
    assertThat(repo.revokeByRef("ref")).isTrue();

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

  @Test
  void metadataMappersConvertTimestampsAndNullableIds() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getString("ref")).thenReturn("owner-3");
    when(rs.getLong("owner_id")).thenReturn(3L);
    when(rs.getString("name")).thenReturn("Owner PAT");
    when(rs.getString("description")).thenReturn(null);
    when(rs.getLong("current_version")).thenReturn(2L);
    when(rs.getBoolean("revoked")).thenReturn(false);
    when(rs.getTimestamp("expires_at")).thenReturn(Timestamp.from(EXPIRES));
    when(rs.getObject("created_by_user_id", Long.class)).thenReturn(null);
    when(jdbc.query(contains("c.owner_id=?"), any(RowMapper.class), eq(3L)))
        .thenAnswer(inv ->
            List.of(((RowMapper<OwnerCredentialMetadata>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.activeOwnerCredential(3L))
        .contains(
            new OwnerCredentialMetadata(
                "owner-3", 3L, "Owner PAT", null, 2L, false, EXPIRES, null));

    ResultSet userRs = mock(ResultSet.class);
    when(userRs.getString("ref")).thenReturn("user-9");
    when(userRs.getLong("user_id")).thenReturn(9L);
    when(userRs.getString("name")).thenReturn("Me");
    when(userRs.getLong("current_version")).thenReturn(1L);
    when(userRs.getTimestamp("expires_at")).thenReturn(null);
    when(userRs.getObject("created_by_user_id", Long.class)).thenReturn(9L);
    when(jdbc.query(contains("c.user_id=?"), any(RowMapper.class), eq(9L)))
        .thenAnswer(inv ->
            List.of(((RowMapper<UserCredentialMetadata>) inv.getArgument(1)).mapRow(userRs, 0)));

    assertThat(repo.activeUserCredential(9L))
        .contains(new UserCredentialMetadata("user-9", 9L, "Me", null, 1L, false, null, 9L));
  }

  @Test
  void lockQueriesMapTypedRowsAndHandles() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(70L);
    when(rs.getString("ref")).thenReturn("owner-2");
    when(rs.getObject("owner_id", Long.class)).thenReturn(2L);
    when(rs.getObject("user_id", Long.class)).thenReturn(null);
    when(rs.getString("name")).thenReturn("Owner");
    when(rs.getLong("current_version")).thenReturn(4L);
    when(rs.getBoolean("revoked")).thenReturn(true);
    when(rs.getObject("created_by_user_id", Long.class)).thenReturn(8L);
    when(rs.getString("quota_identity")).thenReturn("quota");
    LockedCredentialRow expected =
        new LockedCredentialRow(70L, "owner-2", 2L, null, "Owner", null, 4L, true, 8L, "quota");
    when(jdbc.query(contains("WHERE owner_id=? AND NOT revoked"), any(RowMapper.class), eq(2L)))
        .thenAnswer(
            inv -> List.of(((RowMapper<LockedCredentialRow>) inv.getArgument(1)).mapRow(rs, 0)));
    when(jdbc.query(contains("WHERE user_id=? AND NOT revoked"), any(RowMapper.class), eq(9L)))
        .thenReturn(List.of());
    when(jdbc.query(contains("WHERE ref=?"), any(RowMapper.class), eq("owner-2")))
        .thenAnswer(
            inv -> List.of(((RowMapper<LockedCredentialRow>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.lockActiveOwnerCredential(2L)).contains(expected);
    assertThat(repo.lockActiveUserCredential(9L)).isEmpty();
    assertThat(repo.lockCredentialRowByRef("owner-2")).contains(expected);

    ResultSet handleRs = mock(ResultSet.class);
    when(handleRs.getLong("id")).thenReturn(5L);
    when(handleRs.getLong("current_version")).thenReturn(0L);
    when(handleRs.getString("quota_identity")).thenReturn(null);
    when(jdbc.queryForObject(contains("FOR UPDATE"), any(RowMapper.class), eq("ref")))
        .thenAnswer(
            inv -> ((RowMapper<CredentialLockHandle>) inv.getArgument(1)).mapRow(handleRs, 0));
    assertThat(repo.lockCredentialByRef("ref")).isEqualTo(new CredentialLockHandle(5L, 0L, null));
  }

  @Test
  void bindingAndDiscoveryScopeRowsAreTyped() throws Exception {
    UUID context = UUID.randomUUID();
    ResultSet rs = mock(ResultSet.class);
    when(rs.getObject("authorization_context", UUID.class)).thenReturn(context);
    when(rs.getString("ref")).thenReturn("owner-1");
    when(jdbc.query(contains("repository_credential b"), any(RowMapper.class), eq(55L)))
        .thenAnswer(inv ->
            List.of(((RowMapper<RepositoryCredentialBinding>) inv.getArgument(1)).mapRow(rs, 0)));
    when(jdbc.query(contains("credential_discovery_scope WHERE"), any(RowMapper.class), eq(8L)))
        .thenAnswer(inv -> List.of(((RowMapper<UUID>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.activeRepositoryBinding(55L))
        .containsExactly(new RepositoryCredentialBinding(context, "owner-1"));
    assertThat(repo.discoveryScopes(8L)).containsExactly(context);
  }
}
