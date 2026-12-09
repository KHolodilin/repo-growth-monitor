package com.kholodilin.repogrowth.credentials.repository;

import com.kholodilin.repogrowth.common.repository.SqlTime;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.kholodilin.repogrowth.credentials.util.GitHubAccessCheckSql;

@RequiredArgsConstructor
@Repository
public class UserGitHubAccessJdbcRepository {

  public record AccessCheckRow(
      UUID id,
      long userId,
      String credentialRef,
      long credentialVersion,
      String state,
      String resultCode,
      String summary,
      UUID collectionTaskId,
      Instant checkedAt,
      Instant createdAt,
      Instant updatedAt) {}

  private final JdbcTemplate jdbc;

  public void insert(AccessCheckRow row) {
    jdbc.update(
        """
        INSERT INTO user_github_access_check(
          id, user_id, credential_ref, credential_version, state, result_code, summary,
          collection_task_id, checked_at, created_at, updated_at)
        VALUES (?,?,?,?,?,?,?,?,?,?,?)
        """,
        GitHubAccessCheckSql.insertArgs(
            row.id(),
            row.userId(),
            row.credentialRef(),
            row.credentialVersion(),
            row.state(),
            row.resultCode(),
            row.summary(),
            row.collectionTaskId(),
            row.checkedAt(),
            row.createdAt(),
            row.updatedAt()));
  }

  public Optional<AccessCheckRow> findById(UUID id) {
    var rows =
        jdbc.query(
            """
            SELECT id, user_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM user_github_access_check
            WHERE id=?
            """,
            (rs, rowNum) -> map(rs),
            id);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findByIdForUser(UUID id, long userId) {
    var rows =
        jdbc.query(
            """
            SELECT id, user_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM user_github_access_check
            WHERE id=? AND user_id=?
            """,
            (rs, rowNum) -> map(rs),
            id,
            userId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findLatestForUserAndVersion(long userId, long credentialVersion) {
    var rows =
        jdbc.query(
            """
            SELECT id, user_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM user_github_access_check
            WHERE user_id=? AND credential_version=?
            ORDER BY created_at DESC
            LIMIT 1
            """,
            (rs, rowNum) -> map(rs),
            userId,
            credentialVersion);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findInFlightForUserAndVersion(
      long userId, long credentialVersion) {
    var rows =
        jdbc.query(
            """
            SELECT c.id, c.user_id, c.credential_ref, c.credential_version, c.state, c.result_code,
                   c.summary, c.collection_task_id, c.checked_at, c.created_at, c.updated_at
            FROM user_github_access_check c
            LEFT JOIN collection_task t ON t.public_id=c.collection_task_id
            LEFT JOIN collection_request r ON r.id=t.request_id
            WHERE c.user_id=? AND c.credential_version=?
              AND c.state IN ('PENDING','CHECKING')
              AND (
                c.collection_task_id IS NULL
                OR (
                  r.state='ACTIVE'
                  AND t.state IN ('READY','ACCEPTED','RUNNING','RETRY')
                )
              )
            ORDER BY c.created_at DESC
            LIMIT 1
            FOR UPDATE OF c
            """,
            (rs, rowNum) -> map(rs),
            userId,
            credentialVersion);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findByCollectionTaskId(UUID taskPublicId) {
    var rows =
        jdbc.query(
            """
            SELECT id, user_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM user_github_access_check
            WHERE collection_task_id=?
            ORDER BY created_at DESC
            LIMIT 1
            """,
            (rs, rowNum) -> map(rs),
            taskPublicId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public void updateResult(
      UUID id, String state, String resultCode, String summary, Instant checkedAt) {
    jdbc.update(
        """
        UPDATE user_github_access_check
        SET state=?, result_code=?, summary=?, checked_at=?, updated_at=clock_timestamp()
        WHERE id=?
        """,
        state,
        resultCode,
        summary,
        checkedAt == null ? null : Timestamp.from(checkedAt),
        id);
  }

  public List<AccessCheckRow> listRecentForUser(long userId, int limit) {
    return jdbc.query(
        """
        SELECT id, user_id, credential_ref, credential_version, state, result_code, summary,
               collection_task_id, checked_at, created_at, updated_at
        FROM user_github_access_check
        WHERE user_id=?
        ORDER BY created_at DESC
        LIMIT ?
        """,
        (rs, rowNum) -> map(rs),
        userId,
        limit);
  }

  private static AccessCheckRow map(java.sql.ResultSet rs) throws java.sql.SQLException {
    return new AccessCheckRow(
        rs.getObject("id", UUID.class),
        rs.getLong("user_id"),
        rs.getString("credential_ref"),
        rs.getLong("credential_version"),
        rs.getString("state"),
        rs.getString("result_code"),
        rs.getString("summary"),
        rs.getObject("collection_task_id", UUID.class),
        SqlTime.instant(rs.getTimestamp("checked_at")),
        SqlTime.instant(rs.getTimestamp("created_at")),
        SqlTime.instant(rs.getTimestamp("updated_at")));
  }
}
