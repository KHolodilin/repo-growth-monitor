package com.kholodilin.repogrowth.credentials.repository;

import com.kholodilin.repogrowth.common.repository.SqlTime;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepositoryMembershipJdbcRepository {

  public record MembershipRow(
      long userId,
      long repositoryId,
      boolean trackingEnabled,
      String credentialRef,
      boolean accountAccessible,
      Instant discoveredAt,
      Instant updatedAt) {}

  private final JdbcTemplate jdbc;

  public UserRepositoryMembershipJdbcRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public void upsertDiscovered(
      long userId, long repositoryId, String credentialRef, boolean accountAccessible) {
    Instant now = Instant.now();
    jdbc.update(
        """
        INSERT INTO user_repository_membership(
          user_id, repository_id, tracking_enabled, credential_ref, account_accessible,
          discovered_at, updated_at)
        VALUES (?,?,FALSE,?,?,?,?)
        ON CONFLICT (user_id, repository_id) DO UPDATE SET
          credential_ref=EXCLUDED.credential_ref,
          account_accessible=EXCLUDED.account_accessible,
          updated_at=EXCLUDED.updated_at
        """,
        userId,
        repositoryId,
        credentialRef,
        accountAccessible,
        Timestamp.from(now),
        Timestamp.from(now));
  }

  public Optional<MembershipRow> find(long userId, long repositoryId) {
    var rows =
        jdbc.query(
            """
            SELECT user_id, repository_id, tracking_enabled, credential_ref, account_accessible,
                   discovered_at, updated_at
            FROM user_repository_membership
            WHERE user_id=? AND repository_id=?
            """,
            (rs, rowNum) -> map(rs),
            userId,
            repositoryId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public List<MembershipRow> listForUser(long userId) {
    return jdbc.query(
        """
        SELECT user_id, repository_id, tracking_enabled, credential_ref, account_accessible,
               discovered_at, updated_at
        FROM user_repository_membership
        WHERE user_id=?
        ORDER BY repository_id
        """,
        (rs, rowNum) -> map(rs),
        userId);
  }

  public List<MembershipRow> listTrackedForUser(long userId) {
    return jdbc.query(
        """
        SELECT user_id, repository_id, tracking_enabled, credential_ref, account_accessible,
               discovered_at, updated_at
        FROM user_repository_membership
        WHERE user_id=? AND tracking_enabled
        ORDER BY repository_id
        """,
        (rs, rowNum) -> map(rs),
        userId);
  }

  public int countTracked(long userId) {
    Long count =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM user_repository_membership
            WHERE user_id=? AND tracking_enabled
            """,
            Long.class,
            userId);
    return count == null ? 0 : count.intValue();
  }

  public boolean setTracking(
      long userId, long repositoryId, boolean enabled, String credentialRef) {
    return jdbc.update(
            """
            UPDATE user_repository_membership
            SET tracking_enabled=?, credential_ref=COALESCE(?, credential_ref),
                updated_at=clock_timestamp()
            WHERE user_id=? AND repository_id=?
            """,
            enabled,
            credentialRef,
            userId,
            repositoryId)
        == 1;
  }

  public List<Long> trackedRepositoryIds(long userId) {
    return jdbc.queryForList(
        """
        SELECT repository_id FROM user_repository_membership
        WHERE user_id=? AND tracking_enabled
        ORDER BY repository_id
        """,
        Long.class,
        userId);
  }

  private static MembershipRow map(java.sql.ResultSet rs) throws java.sql.SQLException {
    return new MembershipRow(
        rs.getLong("user_id"),
        rs.getLong("repository_id"),
        rs.getBoolean("tracking_enabled"),
        rs.getString("credential_ref"),
        rs.getBoolean("account_accessible"),
        SqlTime.instant(rs.getTimestamp("discovered_at")),
        SqlTime.instant(rs.getTimestamp("updated_at")));
  }
}
