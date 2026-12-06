package com.kholodilin.repogrowth.badges.repository;

import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.common.repository.SqlTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class BadgeJdbcRepository {
  private static final RowMapper<BadgeRecord> MAPPER = BadgeJdbcRepository::mapRow;

  private final JdbcTemplate jdbc;

  public BadgeJdbcRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public BadgeRecord insert(
      String publicId,
      long ownerId,
      Long repositoryId,
      Long kitId,
      BadgeType type,
      BadgeTheme theme,
      String periodWire,
      String configJson,
      boolean published) {
    Long id =
        jdbc.queryForObject(
            """
            INSERT INTO badge(
              public_id, owner_id, repository_id, kit_id, badge_type, theme, period,
              config_json, published)
            VALUES (?,?,?,?,?,?,?,?,?)
            RETURNING id
            """,
            Long.class,
            publicId,
            ownerId,
            repositoryId,
            kitId,
            type.name(),
            theme.name(),
            periodWire,
            configJson,
            published);
    if (id == null) {
      throw new IllegalStateException("Badge insert returned no id");
    }
    return findById(id).orElseThrow();
  }

  public Optional<BadgeRecord> findById(long id) {
    List<BadgeRecord> rows = jdbc.query("SELECT * FROM badge WHERE id=?", MAPPER, id);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<BadgeRecord> findByPublicId(String publicId) {
    List<BadgeRecord> rows = jdbc.query("SELECT * FROM badge WHERE public_id=?", MAPPER, publicId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public List<BadgeRecord> listByOwner(long ownerId) {
    return jdbc.query(
        "SELECT * FROM badge WHERE owner_id=? AND kit_id IS NULL ORDER BY id DESC",
        MAPPER,
        ownerId);
  }

  /** Published badges used by publication-impact analysis, including badges owned by a kit. */
  public List<BadgeRecord> listPublishedByOwner(long ownerId, boolean lockRows) {
    String sql =
        "SELECT * FROM badge WHERE owner_id=? AND published=true ORDER BY id"
            + (lockRows ? " FOR UPDATE" : "");
    return jdbc.query(sql, MAPPER, ownerId);
  }

  /** Serializes publication changes with badge create/update/publish for one owner. */
  public void lockOwner(long ownerId) {
    jdbc.queryForList("SELECT id FROM github_owner WHERE id=? FOR UPDATE", ownerId);
  }

  /** Optimistic lock update. Returns empty when version mismatch. */
  public Optional<BadgeRecord> update(
      long id,
      long expectedVersion,
      BadgeTheme theme,
      String periodWire,
      String configJson,
      Long repositoryId) {
    int updated =
        jdbc.update(
            """
            UPDATE badge
            SET theme=?, period=?, config_json=?, repository_id=?,
                version=version+1, updated_at=clock_timestamp()
            WHERE id=? AND version=?
            """,
            theme.name(),
            periodWire,
            configJson,
            repositoryId,
            id,
            expectedVersion);
    if (updated == 0) {
      return Optional.empty();
    }
    return findById(id);
  }

  public Optional<BadgeRecord> setPublished(long id, boolean published) {
    jdbc.update(
        """
        UPDATE badge
        SET published=?, version=version+1, updated_at=clock_timestamp()
        WHERE id=?
        """,
        published,
        id);
    return findById(id);
  }

  /** Optimistically unpublishes a currently published badge. */
  public Optional<BadgeRecord> unpublish(long id, long expectedVersion) {
    int updated =
        jdbc.update(
            """
            UPDATE badge
            SET published=false, version=version+1, updated_at=clock_timestamp()
            WHERE id=? AND version=? AND published=true
            """,
            id,
            expectedVersion);
    return updated == 0 ? Optional.empty() : findById(id);
  }

  public void insertPublicationAudit(
      long actorId, long badgeId, String beforeJson, String afterJson, String changeId) {
    jdbc.update(
        """
        INSERT INTO publication_audit(
          actor_id, entity_type, entity_id, before_policy, after_policy, request_id)
        VALUES (?, 'BADGE', ?, ?::jsonb, ?::jsonb, ?)
        """,
        actorId,
        badgeId,
        beforeJson,
        afterJson,
        changeId);
  }

  /** Hard-delete a badge row. Caller must remove dependent stats/blocks first. */
  public boolean deleteById(long id) {
    return jdbc.update("DELETE FROM badge WHERE id=?", id) > 0;
  }

  public long incrementLoadCount(long id) {
    Long count =
        jdbc.queryForObject(
            """
            UPDATE badge SET load_count=load_count+1, updated_at=clock_timestamp()
            WHERE id=?
            RETURNING load_count
            """,
            Long.class,
            id);
    return count == null ? 0L : count;
  }

  public long incrementClickCount(long id) {
    Long count =
        jdbc.queryForObject(
            """
            UPDATE badge SET click_count=click_count+1, updated_at=clock_timestamp()
            WHERE id=?
            RETURNING click_count
            """,
            Long.class,
            id);
    return count == null ? 0L : count;
  }

  static BadgeRecord mapRow(ResultSet rs, int rowNum) throws SQLException {
    Long repositoryId = rs.getObject("repository_id") == null ? null : rs.getLong("repository_id");
    Long kitId = rs.getObject("kit_id") == null ? null : rs.getLong("kit_id");
    Timestamp created = rs.getTimestamp("created_at");
    Timestamp updated = rs.getTimestamp("updated_at");
    Instant createdAt = created == null ? Instant.EPOCH : SqlTime.instant(created);
    Instant updatedAt = updated == null ? Instant.EPOCH : SqlTime.instant(updated);
    return new BadgeRecord(
        rs.getLong("id"),
        rs.getString("public_id"),
        rs.getLong("owner_id"),
        repositoryId,
        kitId,
        BadgeType.parse(rs.getString("badge_type")),
        BadgeTheme.parse(rs.getString("theme")),
        BadgePeriods.parse(rs.getString("period")),
        rs.getString("config_json"),
        rs.getBoolean("published"),
        rs.getLong("version"),
        rs.getLong("load_count"),
        rs.getLong("click_count"),
        createdAt,
        updatedAt);
  }
}
