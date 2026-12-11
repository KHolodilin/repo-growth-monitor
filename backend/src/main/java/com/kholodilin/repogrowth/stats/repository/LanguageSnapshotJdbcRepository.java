package com.kholodilin.repogrowth.stats.repository;

import com.kholodilin.repogrowth.stats.model.LanguageSnapshotState;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LanguageSnapshotJdbcRepository implements LanguageSnapshotRepository {

  private static final RowMapper<RepositoryLanguageSnapshot> SNAPSHOT_MAPPER =
      (rs, rowNum) ->
          new RepositoryLanguageSnapshot(
              rs.getLong("id"),
              rs.getLong("repository_id"),
              rs.getString("observation_id"),
              rs.getTimestamp("observed_at").toInstant(),
              rs.getBoolean("empty"),
              rs.getTimestamp("created_at").toInstant(),
              List.of());

  private static final RowMapper<RepositoryLanguageBytes> ITEM_MAPPER =
      (rs, rowNum) -> new RepositoryLanguageBytes(rs.getString("language"), rs.getLong("bytes"));

  private static final RowMapper<LanguageSnapshotState> STATE_MAPPER =
      (rs, rowNum) ->
          new LanguageSnapshotState(
              rs.getLong("repository_id"),
              (Long) rs.getObject("latest_success_snapshot_id"),
              readInstant(rs, "last_attempt_at"),
              readInstant(rs, "last_success_at"),
              rs.getString("last_error_code"),
              rs.getString("last_error_message"));

  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<Long> insertSnapshotIfAbsent(
      long repositoryId, String observationId, Instant observedAt, boolean empty) {
    var key = new GeneratedKeyHolder();
    int inserted =
        jdbc.getJdbcTemplate()
            .update(
                connection -> {
                  var ps =
                      connection.prepareStatement(
                          """
                          INSERT INTO repository_language_snapshot
                            (repository_id, observation_id, observed_at, empty)
                          VALUES (?, ?, ?, ?)
                          ON CONFLICT (repository_id, observation_id) DO NOTHING
                          RETURNING id
                          """,
                          new String[] {"id"});
                  try {
                    ps.setLong(1, repositoryId);
                    ps.setString(2, observationId);
                    ps.setTimestamp(3, Timestamp.from(observedAt));
                    ps.setBoolean(4, empty);
                    return ps;
                  } catch (SQLException ex) {
                    ps.close();
                    throw ex;
                  }
                },
                key);
    if (inserted == 0) {
      return Optional.empty();
    }
    Number id = key.getKey();
    return id == null ? Optional.empty() : Optional.of(id.longValue());
  }

  @Override
  public void insertItems(long snapshotId, List<RepositoryLanguageBytes> items) {
    for (RepositoryLanguageBytes item : items) {
      jdbc.getJdbcTemplate()
          .update(
              "INSERT INTO repository_language_snapshot_item (snapshot_id, language, bytes) VALUES (?,?,?)",
              snapshotId,
              item.language(),
              item.bytes());
    }
  }

  @Override
  public void recordSuccess(long repositoryId, long snapshotId, Instant observedAt) {
    jdbc.getJdbcTemplate()
        .update(
            """
            INSERT INTO repository_language_state (
                repository_id, latest_success_snapshot_id, last_attempt_at, last_success_at,
                last_error_code, last_error_message
            )
            VALUES (?, ?, ?, ?, NULL, NULL)
            ON CONFLICT (repository_id) DO UPDATE SET
                last_attempt_at = EXCLUDED.last_attempt_at,
                last_success_at = EXCLUDED.last_success_at,
                last_error_code = NULL,
                last_error_message = NULL,
                latest_success_snapshot_id = CASE
                    WHEN repository_language_state.latest_success_snapshot_id IS NULL
                      THEN EXCLUDED.latest_success_snapshot_id
                    WHEN (
                        SELECT observed_at FROM repository_language_snapshot
                        WHERE id = repository_language_state.latest_success_snapshot_id
                    ) <= (
                        SELECT observed_at FROM repository_language_snapshot
                        WHERE id = EXCLUDED.latest_success_snapshot_id
                    )
                      THEN EXCLUDED.latest_success_snapshot_id
                    ELSE repository_language_state.latest_success_snapshot_id
                END
            """,
            repositoryId,
            snapshotId,
            Timestamp.from(observedAt),
            Timestamp.from(observedAt));
  }

  @Override
  public void recordFailure(
      long repositoryId, Instant attemptedAt, String errorCode, String errorMessage) {
    jdbc.getJdbcTemplate()
        .update(
            """
            INSERT INTO repository_language_state (
                repository_id, last_attempt_at, last_error_code, last_error_message
            )
            VALUES (?, ?, ?, ?)
            ON CONFLICT (repository_id) DO UPDATE SET
                last_attempt_at = EXCLUDED.last_attempt_at,
                last_error_code = EXCLUDED.last_error_code,
                last_error_message = EXCLUDED.last_error_message
            """,
            repositoryId,
            Timestamp.from(attemptedAt),
            errorCode,
            errorMessage);
  }

  @Override
  public Optional<LanguageSnapshotState> findState(long repositoryId) {
    return jdbc
        .getJdbcTemplate()
        .query(
            """
            SELECT repository_id, latest_success_snapshot_id, last_attempt_at, last_success_at,
                   last_error_code, last_error_message
            FROM repository_language_state
            WHERE repository_id = ?
            """,
            STATE_MAPPER,
            repositoryId)
        .stream()
        .findFirst();
  }

  @Override
  public Map<Long, RepositoryLanguageSnapshot> findLatestSuccessByRepositoryIds(
      Collection<Long> repositoryIds) {
    if (repositoryIds.isEmpty()) {
      return Map.of();
    }
    var params = new MapSqlParameterSource("ids", repositoryIds);
    List<RepositoryLanguageSnapshot> headers =
        jdbc.query(
            """
            SELECT s.id, s.repository_id, s.observation_id, s.observed_at, s.empty, s.created_at
            FROM repository_language_state st
            JOIN repository_language_snapshot s ON s.id = st.latest_success_snapshot_id
            WHERE st.repository_id IN (:ids)
            """,
            params,
            SNAPSHOT_MAPPER);
    if (headers.isEmpty()) {
      return Map.of();
    }
    List<Long> snapshotIds = headers.stream().map(RepositoryLanguageSnapshot::id).toList();
    Map<Long, List<RepositoryLanguageBytes>> itemsBySnapshot = loadItems(snapshotIds);
    Map<Long, RepositoryLanguageSnapshot> byRepository = new HashMap<>();
    for (RepositoryLanguageSnapshot header : headers) {
      byRepository.put(
          header.repositoryId(),
          new RepositoryLanguageSnapshot(
              header.id(),
              header.repositoryId(),
              header.observationId(),
              header.observedAt(),
              header.empty(),
              header.createdAt(),
              itemsBySnapshot.getOrDefault(header.id(), List.of())));
    }
    return byRepository;
  }

  private Map<Long, List<RepositoryLanguageBytes>> loadItems(List<Long> snapshotIds) {
    var params = new MapSqlParameterSource("ids", snapshotIds);
    List<RowItem> rows =
        jdbc.query(
            """
            SELECT snapshot_id, language, bytes
            FROM repository_language_snapshot_item
            WHERE snapshot_id IN (:ids)
            ORDER BY snapshot_id, bytes DESC, language
            """,
            params,
            (rs, rowNum) -> new RowItem(rs.getLong("snapshot_id"), ITEM_MAPPER.mapRow(rs, rowNum)));
    Map<Long, List<RepositoryLanguageBytes>> items = new HashMap<>();
    for (RowItem row : rows) {
      items.computeIfAbsent(row.snapshotId(), ignored -> new ArrayList<>()).add(row.item());
    }
    return items;
  }

  private static Instant readInstant(ResultSet rs, String column) throws SQLException {
    Timestamp value = rs.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }

  private record RowItem(long snapshotId, RepositoryLanguageBytes item) {}
}
