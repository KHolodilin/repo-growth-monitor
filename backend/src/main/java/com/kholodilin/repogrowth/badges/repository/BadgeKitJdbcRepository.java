package com.kholodilin.repogrowth.badges.repository;

import com.kholodilin.repogrowth.badges.model.BadgeKitBlock;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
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
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BadgeKitJdbcRepository {
  private static final RowMapper<BadgeKitRecord> MAPPER = BadgeKitJdbcRepository::mapRow;
  private static final RowMapper<BadgeKitBlock> BLOCK_MAPPER =
      (rs, rowNum) ->
          new BadgeKitBlock(
              rs.getLong("kit_id"),
              rs.getLong("badge_id"),
              rs.getInt("sort_order"),
              rs.getBoolean("enabled"));

  private final JdbcTemplate jdbc;

  public BadgeKitJdbcRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public BadgeKitRecord insert(
      String publicId,
      long ownerId,
      BadgeTheme theme,
      String periodWire,
      String configJson,
      boolean published) {
    Long id =
        jdbc.queryForObject(
            """
            INSERT INTO badge_kit(public_id, owner_id, theme, period, config_json, published)
            VALUES (?,?,?,?,?,?)
            RETURNING id
            """,
            Long.class,
            publicId,
            ownerId,
            theme.name(),
            periodWire,
            configJson,
            published);
    if (id == null) {
      throw new IllegalStateException("Badge kit insert returned no id");
    }
    return findById(id).orElseThrow();
  }

  public Optional<BadgeKitRecord> findById(long id) {
    List<BadgeKitRecord> rows = jdbc.query("SELECT * FROM badge_kit WHERE id=?", MAPPER, id);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<BadgeKitRecord> findByPublicId(String publicId) {
    List<BadgeKitRecord> rows =
        jdbc.query("SELECT * FROM badge_kit WHERE public_id=?", MAPPER, publicId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public List<BadgeKitRecord> listByOwner(long ownerId) {
    return jdbc.query("SELECT * FROM badge_kit WHERE owner_id=? ORDER BY id DESC", MAPPER, ownerId);
  }

  public Optional<BadgeKitRecord> update(
      long id, long expectedVersion, BadgeTheme theme, String periodWire, String configJson) {
    int updated =
        jdbc.update(
            """
            UPDATE badge_kit
            SET theme=?, period=?, config_json=?, version=version+1, updated_at=clock_timestamp()
            WHERE id=? AND version=?
            """,
            theme.name(),
            periodWire,
            configJson,
            id,
            expectedVersion);
    if (updated == 0) {
      return Optional.empty();
    }
    return findById(id);
  }

  public Optional<BadgeKitRecord> setPublished(long id, boolean published) {
    jdbc.update(
        """
        UPDATE badge_kit
        SET published=?, version=version+1, updated_at=clock_timestamp()
        WHERE id=?
        """,
        published,
        id);
    return findById(id);
  }

  public void insertBlock(long kitId, long badgeId, int sortOrder, boolean enabled) {
    jdbc.update(
        """
        INSERT INTO badge_kit_block(kit_id, badge_id, sort_order, enabled)
        VALUES (?,?,?,?)
        """,
        kitId,
        badgeId,
        sortOrder,
        enabled);
  }

  public List<BadgeKitBlock> listBlocks(long kitId) {
    return jdbc.query(
        "SELECT * FROM badge_kit_block WHERE kit_id=? ORDER BY sort_order, badge_id",
        BLOCK_MAPPER,
        kitId);
  }

  @Transactional
  public void replaceBlocks(long kitId, List<BadgeKitBlock> blocks) {
    jdbc.update("DELETE FROM badge_kit_block WHERE kit_id=?", kitId);
    for (BadgeKitBlock block : blocks) {
      insertBlock(kitId, block.badgeId(), block.sortOrder(), block.enabled());
    }
  }

  public void setBlockEnabled(long kitId, long badgeId, boolean enabled) {
    jdbc.update(
        "UPDATE badge_kit_block SET enabled=? WHERE kit_id=? AND badge_id=?",
        enabled,
        kitId,
        badgeId);
  }

  public void deleteBlocks(long kitId) {
    jdbc.update("DELETE FROM badge_kit_block WHERE kit_id=?", kitId);
  }

  public void deleteBlocksForBadge(long badgeId) {
    jdbc.update("DELETE FROM badge_kit_block WHERE badge_id=?", badgeId);
  }

  /** Hard-delete a kit row. Caller must remove blocks and member badges first. */
  public boolean deleteById(long id) {
    return jdbc.update("DELETE FROM badge_kit WHERE id=?", id) > 0;
  }

  static BadgeKitRecord mapRow(ResultSet rs, int rowNum) throws SQLException {
    Timestamp created = rs.getTimestamp("created_at");
    Timestamp updated = rs.getTimestamp("updated_at");
    Instant createdAt = created == null ? Instant.EPOCH : SqlTime.instant(created);
    Instant updatedAt = updated == null ? Instant.EPOCH : SqlTime.instant(updated);
    return new BadgeKitRecord(
        rs.getLong("id"),
        rs.getString("public_id"),
        rs.getLong("owner_id"),
        BadgeTheme.parse(rs.getString("theme")),
        BadgePeriods.parse(rs.getString("period")),
        rs.getString("config_json"),
        rs.getBoolean("published"),
        rs.getLong("version"),
        createdAt,
        updatedAt);
  }
}
