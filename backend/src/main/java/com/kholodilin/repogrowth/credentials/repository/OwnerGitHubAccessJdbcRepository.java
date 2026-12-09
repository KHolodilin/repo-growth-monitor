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
public class OwnerGitHubAccessJdbcRepository {

  public record AccessCheckRow(
      UUID id,
      long ownerId,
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
        INSERT INTO owner_github_access_check(
          id, owner_id, credential_ref, credential_version, state, result_code, summary,
          collection_task_id, checked_at, created_at, updated_at)
        VALUES (?,?,?,?,?,?,?,?,?,?,?)
        """,
        GitHubAccessCheckSql.insertArgs(
            row.id(),
            row.ownerId(),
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
            SELECT id, owner_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM owner_github_access_check
            WHERE id=?
            """,
            (rs, rowNum) -> map(rs),
            id);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findByIdForOwner(UUID id, long ownerId) {
    var rows =
        jdbc.query(
            """
            SELECT id, owner_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM owner_github_access_check
            WHERE id=? AND owner_id=?
            """,
            (rs, rowNum) -> map(rs),
            id,
            ownerId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findLatestForOwnerAndVersion(
      long ownerId, long credentialVersion) {
    var rows =
        jdbc.query(
            """
            SELECT id, owner_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM owner_github_access_check
            WHERE owner_id=? AND credential_version=?
            ORDER BY created_at DESC
            LIMIT 1
            """,
            (rs, rowNum) -> map(rs),
            ownerId,
            credentialVersion);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findLatestForOwner(long ownerId) {
    var rows =
        jdbc.query(
            """
            SELECT id, owner_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM owner_github_access_check
            WHERE owner_id=?
            ORDER BY created_at DESC
            LIMIT 1
            """,
            (rs, rowNum) -> map(rs),
            ownerId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findInFlightForOwnerAndVersion(
      long ownerId, long credentialVersion) {
    var rows =
        jdbc.query(
            """
            SELECT c.id, c.owner_id, c.credential_ref, c.credential_version, c.state, c.result_code,
                   c.summary, c.collection_task_id, c.checked_at, c.created_at, c.updated_at
            FROM owner_github_access_check c
            LEFT JOIN collection_task t ON t.public_id=c.collection_task_id
            LEFT JOIN collection_request r ON r.id=t.request_id
            WHERE c.owner_id=? AND c.credential_version=?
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
            ownerId,
            credentialVersion);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<AccessCheckRow> findByCollectionTaskId(UUID taskPublicId) {
    var rows =
        jdbc.query(
            """
            SELECT id, owner_id, credential_ref, credential_version, state, result_code, summary,
                   collection_task_id, checked_at, created_at, updated_at
            FROM owner_github_access_check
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
        UPDATE owner_github_access_check
        SET state=?, result_code=?, summary=?, checked_at=?, updated_at=clock_timestamp()
        WHERE id=?
        """,
        state,
        resultCode,
        summary,
        checkedAt == null ? null : Timestamp.from(checkedAt),
        id);
  }

  public void markChecking(UUID id) {
    jdbc.update(
        """
        UPDATE owner_github_access_check
        SET state='CHECKING', updated_at=clock_timestamp()
        WHERE id=? AND state='PENDING'
        """,
        id);
  }

  public List<AccessCheckRow> listRecentForOwner(long ownerId, int limit) {
    return jdbc.query(
        """
        SELECT id, owner_id, credential_ref, credential_version, state, result_code, summary,
               collection_task_id, checked_at, created_at, updated_at
        FROM owner_github_access_check
        WHERE owner_id=?
        ORDER BY created_at DESC
        LIMIT ?
        """,
        (rs, rowNum) -> map(rs),
        ownerId,
        limit);
  }

  private static AccessCheckRow map(java.sql.ResultSet rs) throws java.sql.SQLException {
    return new AccessCheckRow(
        rs.getObject("id", UUID.class),
        rs.getLong("owner_id"),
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
