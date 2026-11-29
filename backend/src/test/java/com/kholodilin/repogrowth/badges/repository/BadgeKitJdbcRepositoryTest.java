package com.kholodilin.repogrowth.badges.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeKitBlock;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class BadgeKitJdbcRepositoryTest {
  JdbcTemplate jdbc;
  BadgeKitJdbcRepository repo;
  BadgeKitRecord mapped;

  @BeforeEach
  void setUp() throws Exception {
    jdbc = mock(JdbcTemplate.class);
    repo = new BadgeKitJdbcRepository(jdbc);
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(8L);
    when(rs.getString("public_id")).thenReturn("kit");
    when(rs.getLong("owner_id")).thenReturn(1L);
    when(rs.getString("theme")).thenReturn("DARK");
    when(rs.getString("period")).thenReturn("7d");
    when(rs.getString("config_json")).thenReturn("{}");
    when(rs.getBoolean("published")).thenReturn(true);
    when(rs.getLong("version")).thenReturn(1L);
    when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(Instant.EPOCH));
    when(rs.getTimestamp("updated_at")).thenReturn(Timestamp.from(Instant.EPOCH));
    mapped = BadgeKitJdbcRepository.mapRow(rs, 0);
  }

  @Test
  void insertFindListUpdatePublicationAndBlocks() {
    when(jdbc.queryForObject(anyString(), eq(Long.class), any(), any(), any(), any(), any(), any()))
        .thenReturn(8L);
    when(jdbc.query(anyString(), any(RowMapper.class), eq(8L))).thenReturn(List.of(mapped));
    assertThat(repo.insert("kit", 1L, BadgeTheme.DARK, "7d", "{}", true)).isEqualTo(mapped);

    when(jdbc.query(anyString(), any(RowMapper.class), eq("kit"))).thenReturn(List.of(mapped));
    assertThat(repo.findByPublicId("kit")).contains(mapped);
    when(jdbc.query(anyString(), any(RowMapper.class), eq("missing"))).thenReturn(List.of());
    assertThat(repo.findByPublicId("missing")).isEmpty();

    when(jdbc.query(anyString(), any(RowMapper.class), eq(1L))).thenReturn(List.of(mapped));
    assertThat(repo.listByOwner(1L)).containsExactly(mapped);

    when(jdbc.update(anyString(), any(), any(), any(), any(), any())).thenReturn(0);
    assertThat(repo.update(8L, 0L, BadgeTheme.LIGHT, "30d", "{}")).isEmpty();
    when(jdbc.update(anyString(), any(), any(), any(), any(), any())).thenReturn(1);
    assertThat(repo.update(8L, 1L, BadgeTheme.LIGHT, "30d", "{}")).contains(mapped);

    when(jdbc.update(anyString(), eq(false), eq(8L))).thenReturn(1);
    assertThat(repo.setPublished(8L, false)).contains(mapped);

    AtomicReference<RowMapper<BadgeKitBlock>> blockMapper = new AtomicReference<>();
    when(jdbc.query(anyString(), any(RowMapper.class), eq(8L)))
        .thenAnswer(inv -> {
          Object mapper = inv.getArgument(1);
          if (mapper instanceof RowMapper<?> rm) {
            // distinguish kit vs block queries by SQL
            String sql = inv.getArgument(0);
            if (sql.contains("badge_kit_block")) {
              blockMapper.set((RowMapper<BadgeKitBlock>) rm);
              ResultSet brs = mock(ResultSet.class);
              when(brs.getLong("kit_id")).thenReturn(8L);
              when(brs.getLong("badge_id")).thenReturn(5L);
              when(brs.getInt("sort_order")).thenReturn(0);
              when(brs.getBoolean("enabled")).thenReturn(true);
              return List.of(rm.mapRow(brs, 0));
            }
          }
          return List.of(mapped);
        });
    assertThat(repo.listBlocks(8L)).containsExactly(new BadgeKitBlock(8L, 5L, 0, true));

    repo.insertBlock(8L, 5L, 0, true);
    verify(jdbc).update(anyString(), eq(8L), eq(5L), eq(0), eq(true));
    repo.replaceBlocks(8L, List.of(new BadgeKitBlock(8L, 5L, 1, false)));
    verify(jdbc).update("DELETE FROM badge_kit_block WHERE kit_id=?", 8L);
    repo.setBlockEnabled(8L, 5L, false);
    verify(jdbc)
        .update(
            "UPDATE badge_kit_block SET enabled=? WHERE kit_id=? AND badge_id=?", false, 8L, 5L);

    when(jdbc.query(anyString(), any(RowMapper.class), eq(8L))).thenReturn(List.of());
    assertThat(repo.findById(8L)).isEmpty();
    assertThat(repo.setPublished(8L, true)).isEmpty();
  }

  @Test
  void mapRowAllowsNullTimestamps() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(1L);
    when(rs.getString("public_id")).thenReturn("k");
    when(rs.getLong("owner_id")).thenReturn(1L);
    when(rs.getString("theme")).thenReturn("LIGHT");
    when(rs.getString("period")).thenReturn("30d");
    when(rs.getString("config_json")).thenReturn("{}");
    when(rs.getBoolean("published")).thenReturn(true);
    when(rs.getLong("version")).thenReturn(0L);
    when(rs.getTimestamp("created_at")).thenReturn(null);
    when(rs.getTimestamp("updated_at")).thenReturn(null);
    assertThat(BadgeKitJdbcRepository.mapRow(rs, 0).createdAt()).isEqualTo(Instant.EPOCH);
  }
}
