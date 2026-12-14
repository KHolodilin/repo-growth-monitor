package com.kholodilin.repogrowth.stats.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.stats.model.LanguageSnapshotState;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.KeyHolder;

class LanguageSnapshotJdbcRepositoryTest {

  private static final Instant AT = Instant.parse("2026-12-09T10:00:00Z");

  private NamedParameterJdbcTemplate named;
  private JdbcTemplate jdbc;
  private LanguageSnapshotJdbcRepository repository;

  @BeforeEach
  void setUp() {
    named = mock(NamedParameterJdbcTemplate.class);
    jdbc = mock(JdbcTemplate.class);
    when(named.getJdbcTemplate()).thenReturn(jdbc);
    repository = new LanguageSnapshotJdbcRepository(named);
  }

  @Test
  void insertBindsReturningIdAndTreatsConflictAsAbsent() throws Exception {
    stubInsert(1, 77L);
    assertThat(repository.insertSnapshotIfAbsent(42L, "obs-1", AT, false)).contains(77L);

    stubInsert(0, null);
    assertThat(repository.insertSnapshotIfAbsent(42L, "obs-1", AT, true)).isEmpty();

    stubInsert(1, null);
    assertThat(repository.insertSnapshotIfAbsent(42L, "obs-2", AT, false)).isEmpty();
  }

  @Test
  void insertClosesStatementWhenBindingThrows() throws Exception {
    Connection connection = mock(Connection.class);
    PreparedStatement ps = mock(PreparedStatement.class);
    when(connection.prepareStatement(anyString(), any(String[].class))).thenReturn(ps);
    doThrow(new SQLException("bind")).when(ps).setLong(eq(1), anyLong());
    when(jdbc.update(any(PreparedStatementCreator.class), any(KeyHolder.class)))
        .thenAnswer(invocation -> {
          PreparedStatementCreator creator = invocation.getArgument(0);
          creator.createPreparedStatement(connection);
          return 0;
        });

    assertThatThrownBy(() -> repository.insertSnapshotIfAbsent(42L, "obs", AT, false))
        .isInstanceOf(SQLException.class)
        .hasMessage("bind");
    verify(ps).close();
  }

  @Test
  void insertItemsWritesEachLanguageRow() {
    repository.insertItems(
        9L, List.of(new RepositoryLanguageBytes("Java", 12), new RepositoryLanguageBytes("Go", 3)));
    verify(jdbc)
        .update(
            "INSERT INTO repository_language_snapshot_item (snapshot_id, language, bytes) VALUES (?,?,?)",
            9L,
            "Java",
            12L);
    verify(jdbc)
        .update(
            "INSERT INTO repository_language_snapshot_item (snapshot_id, language, bytes) VALUES (?,?,?)",
            9L,
            "Go",
            3L);

    repository.insertItems(9L, List.of());
    verify(jdbc, never())
        .update(
            eq(
                "INSERT INTO repository_language_snapshot_item (snapshot_id, language, bytes) VALUES (?,?,?)"),
            eq(9L),
            eq("Rust"),
            anyLong());
  }

  @Test
  void recordSuccessAndFailureUpsertState() {
    repository.recordSuccess(42L, 9L, AT);
    verify(jdbc)
        .update(
            org.mockito.ArgumentMatchers.contains("INSERT INTO repository_language_state"),
            eq(42L),
            eq(9L),
            eq(Timestamp.from(AT)),
            eq(Timestamp.from(AT)));

    repository.recordFailure(42L, AT, "SOURCE_UNAVAILABLE", "timeout");
    verify(jdbc)
        .update(
            org.mockito.ArgumentMatchers.contains("last_error_code"),
            eq(42L),
            eq(Timestamp.from(AT)),
            eq("SOURCE_UNAVAILABLE"),
            eq("timeout"));
  }

  @Test
  void findStateMapsNullableTimestamps() throws Exception {
    when(jdbc.query(anyString(), any(RowMapper.class), eq(42L))).thenReturn(List.of());
    assertThat(repository.findState(42L)).isEmpty();

    when(jdbc.query(anyString(), any(RowMapper.class), eq(42L)))
        .thenAnswer(invocation -> {
          RowMapper<LanguageSnapshotState> rowMapper = invocation.getArgument(1);
          return List.of(rowMapper.mapRow(stateRs(false), 0));
        });
    LanguageSnapshotState empty = repository.findState(42L).orElseThrow();
    assertThat(empty.latestSuccessSnapshotId()).isNull();
    assertThat(empty.lastAttemptAt()).isNull();
    assertThat(empty.lastSuccessAt()).isNull();

    when(jdbc.query(anyString(), any(RowMapper.class), eq(42L)))
        .thenAnswer(invocation -> {
          RowMapper<LanguageSnapshotState> rowMapper = invocation.getArgument(1);
          return List.of(rowMapper.mapRow(stateRs(true), 0));
        });
    LanguageSnapshotState filled = repository.findState(42L).orElseThrow();
    assertThat(filled.latestSuccessSnapshotId()).isEqualTo(9L);
    assertThat(filled.lastAttemptAt()).isEqualTo(AT);
    assertThat(filled.lastSuccessAt()).isEqualTo(AT);
    assertThat(filled.lastErrorCode()).isEqualTo("SOURCE_UNAVAILABLE");
  }

  @Test
  void findLatestReturnsEmptyForMissingIdsAndLoadsItemsWhenPresent() throws Exception {
    assertThat(repository.findLatestSuccessByRepositoryIds(List.of())).isEmpty();

    when(named.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
        .thenReturn(List.of());
    assertThat(repository.findLatestSuccessByRepositoryIds(List.of(42L))).isEmpty();

    when(named.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
        .thenAnswer(invocation -> {
          String sql = invocation.getArgument(0);
          RowMapper<?> mapper = invocation.getArgument(2);
          if (sql.contains("repository_language_snapshot_item")) {
            return List.of(mapper.mapRow(itemRs(9L, "Java", 20), 0));
          }
          return List.of(mapper.mapRow(snapshotRs(), 0));
        });
    Map<Long, RepositoryLanguageSnapshot> found =
        repository.findLatestSuccessByRepositoryIds(List.of(42L));
    RepositoryLanguageSnapshot snapshot = found.get(42L);
    assertThat(snapshot.id()).isEqualTo(9L);
    assertThat(snapshot.observationId()).isEqualTo("obs-1");
    assertThat(snapshot.empty()).isFalse();
    assertThat(snapshot.bytesByLanguage()).containsExactly(new RepositoryLanguageBytes("Java", 20));

    when(named.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
        .thenAnswer(invocation -> {
          String sql = invocation.getArgument(0);
          RowMapper<?> mapper = invocation.getArgument(2);
          if (sql.contains("repository_language_snapshot_item")) {
            return List.of();
          }
          return List.of(mapper.mapRow(snapshotRs(), 0));
        });
    assertThat(repository.findLatestSuccessByRepositoryIds(List.of(42L)).get(42L).bytesByLanguage())
        .isEmpty();
  }

  private void stubInsert(int inserted, Long id) throws SQLException {
    when(jdbc.update(any(PreparedStatementCreator.class), any(KeyHolder.class)))
        .thenAnswer(invocation -> {
          PreparedStatementCreator creator = invocation.getArgument(0);
          KeyHolder keys = invocation.getArgument(1);
          Connection connection = mock(Connection.class);
          PreparedStatement ps = mock(PreparedStatement.class);
          when(connection.prepareStatement(anyString(), any(String[].class))).thenReturn(ps);
          creator.createPreparedStatement(connection);
          verify(ps).setLong(1, 42L);
          verify(ps).setTimestamp(eq(3), eq(Timestamp.from(AT)));
          if (id != null) {
            keys.getKeyList().add(Map.of("id", id));
          }
          return inserted;
        });
  }

  private static ResultSet stateRs(boolean filled) throws SQLException {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("repository_id")).thenReturn(42L);
    if (filled) {
      when(rs.getObject("latest_success_snapshot_id")).thenReturn(9L);
      when(rs.getTimestamp("last_attempt_at")).thenReturn(Timestamp.from(AT));
      when(rs.getTimestamp("last_success_at")).thenReturn(Timestamp.from(AT));
      when(rs.getString("last_error_code")).thenReturn("SOURCE_UNAVAILABLE");
      when(rs.getString("last_error_message")).thenReturn("timeout");
    } else {
      when(rs.getObject("latest_success_snapshot_id")).thenReturn(null);
      when(rs.getTimestamp("last_attempt_at")).thenReturn(null);
      when(rs.getTimestamp("last_success_at")).thenReturn(null);
      when(rs.getString("last_error_code")).thenReturn(null);
      when(rs.getString("last_error_message")).thenReturn(null);
    }
    return rs;
  }

  private static ResultSet snapshotRs() throws SQLException {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(9L);
    when(rs.getLong("repository_id")).thenReturn(42L);
    when(rs.getString("observation_id")).thenReturn("obs-1");
    when(rs.getTimestamp("observed_at")).thenReturn(Timestamp.from(AT));
    when(rs.getBoolean("empty")).thenReturn(false);
    when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(AT.plusSeconds(5)));
    return rs;
  }

  private static ResultSet itemRs(long snapshotId, String language, long bytes)
      throws SQLException {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("snapshot_id")).thenReturn(snapshotId);
    when(rs.getString("language")).thenReturn(language);
    when(rs.getLong("bytes")).thenReturn(bytes);
    return rs;
  }
}
