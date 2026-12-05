package com.kholodilin.repogrowth.badges.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class BadgeJdbcRepositoryTest {
  JdbcTemplate jdbc;
  BadgeJdbcRepository repo;
  BadgeRecord mapped;

  @BeforeEach
  void setUp() throws Exception {
    jdbc = mock(JdbcTemplate.class);
    repo = new BadgeJdbcRepository(jdbc);
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(5L);
    when(rs.getString("public_id")).thenReturn("abc");
    when(rs.getLong("owner_id")).thenReturn(9L);
    when(rs.getObject("repository_id")).thenReturn(11L);
    when(rs.getLong("repository_id")).thenReturn(11L);
    when(rs.getObject("kit_id")).thenReturn(8L);
    when(rs.getLong("kit_id")).thenReturn(8L);
    when(rs.getString("badge_type")).thenReturn("REPOSITORY");
    when(rs.getString("theme")).thenReturn("DARK");
    when(rs.getString("period")).thenReturn("7d");
    when(rs.getString("config_json")).thenReturn("{}");
    when(rs.getBoolean("published")).thenReturn(true);
    when(rs.getLong("version")).thenReturn(2L);
    when(rs.getLong("load_count")).thenReturn(3L);
    when(rs.getLong("click_count")).thenReturn(1L);
    when(rs.getTimestamp("created_at"))
        .thenReturn(Timestamp.from(Instant.parse("2024-01-01T00:00:00Z")));
    when(rs.getTimestamp("updated_at")).thenReturn(null);
    mapped = BadgeJdbcRepository.mapRow(rs, 0);
    assertThat(mapped.repositoryId()).isEqualTo(11L);
    assertThat(mapped.kitId()).isEqualTo(8L);
    assertThat(mapped.updatedAt()).isEqualTo(Instant.EPOCH);
  }

  @Test
  void insertFindListUpdateOptimisticLockAndCounters() {
    when(jdbc.queryForObject(
            anyString(),
            eq(Long.class),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any()))
        .thenReturn(5L);
    when(jdbc.query(anyString(), any(RowMapper.class), eq(5L))).thenReturn(List.of(mapped));
    assertThat(
            repo.insert(
                "abc", 9L, 11L, 8L, BadgeType.REPOSITORY, BadgeTheme.DARK, "7d", "{}", true))
        .isEqualTo(mapped);

    when(jdbc.query(anyString(), any(RowMapper.class), eq("abc"))).thenReturn(List.of(mapped));
    assertThat(repo.findByPublicId("abc")).contains(mapped);
    when(jdbc.query(anyString(), any(RowMapper.class), eq("missing"))).thenReturn(List.of());
    assertThat(repo.findByPublicId("missing")).isEmpty();

    when(jdbc.query(anyString(), any(RowMapper.class), eq(9L))).thenReturn(List.of(mapped));
    assertThat(repo.listByOwner(9L)).containsExactly(mapped);

    when(jdbc.update(anyString(), any(), any(), any(), any(), any(), any())).thenReturn(0);
    assertThat(repo.update(5L, 1L, BadgeTheme.LIGHT, "30d", "{}", null)).isEmpty();
    when(jdbc.update(anyString(), any(), any(), any(), any(), any(), any())).thenReturn(1);
    assertThat(repo.update(5L, 2L, BadgeTheme.LIGHT, "30d", "{}", 11L)).contains(mapped);

    when(jdbc.update(anyString(), eq(false), eq(5L))).thenReturn(1);
    assertThat(repo.setPublished(5L, false)).contains(mapped);

    when(jdbc.queryForObject(anyString(), eq(Long.class), eq(5L))).thenReturn(null);
    assertThat(repo.incrementLoadCount(5L)).isEqualTo(0L);
    when(jdbc.queryForObject(anyString(), eq(Long.class), eq(5L))).thenReturn(4L);
    assertThat(repo.incrementClickCount(5L)).isEqualTo(4L);

    when(jdbc.queryForObject(anyString(), eq(Long.class), eq(5L))).thenReturn(null);
    assertThat(repo.incrementClickCount(5L)).isEqualTo(0L);

    when(jdbc.query(anyString(), any(RowMapper.class), eq(5L))).thenReturn(List.of());
    assertThat(repo.findById(5L)).isEmpty();
    when(jdbc.update(anyString(), eq(false), eq(5L))).thenReturn(1);
    assertThat(repo.setPublished(5L, false)).isEmpty();
  }

  @Test
  void insertRejectsNullIdAndDeleteByIdReportsRows() {
    when(jdbc.queryForObject(
            anyString(),
            eq(Long.class),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any()))
        .thenReturn(null);
    assertThatThrownBy(() ->
            repo.insert(
                "abc", 9L, null, null, BadgeType.PROFILE, BadgeTheme.LIGHT, "30d", "{}", true))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no id");

    when(jdbc.update(anyString(), eq(5L))).thenReturn(1);
    assertThat(repo.deleteById(5L)).isTrue();
    when(jdbc.update(anyString(), eq(6L))).thenReturn(0);
    assertThat(repo.deleteById(6L)).isFalse();
  }

  @Test
  void impactListIncludesKitBadgesAndUnpublishUsesVersion() {
    when(jdbc.query(contains("published=true"), any(RowMapper.class), eq(9L)))
        .thenReturn(List.of(mapped));
    assertThat(repo.listPublishedByOwner(9L, true)).containsExactly(mapped);
    verify(jdbc).query(contains("ORDER BY id FOR UPDATE"), any(RowMapper.class), eq(9L));

    when(jdbc.update(anyString(), eq(5L), eq(2L))).thenReturn(1);
    when(jdbc.query(anyString(), any(RowMapper.class), eq(5L))).thenReturn(List.of(mapped));
    assertThat(repo.unpublish(5L, 2L)).contains(mapped);
    when(jdbc.update(anyString(), eq(5L), eq(1L))).thenReturn(0);
    assertThat(repo.unpublish(5L, 1L)).isEmpty();

    repo.lockOwner(9L);
    verify(jdbc).queryForList(contains("github_owner"), eq(9L));
    repo.insertPublicationAudit(7L, 5L, "{}", "{}", "change");
    verify(jdbc)
        .update(contains("publication_audit"), eq(7L), eq(5L), eq("{}"), eq("{}"), eq("change"));
  }

  @Test
  void mapRowAllowsNullRepositoryKitAndTimestamps() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(1L);
    when(rs.getString("public_id")).thenReturn("x");
    when(rs.getLong("owner_id")).thenReturn(1L);
    when(rs.getObject("repository_id")).thenReturn(null);
    when(rs.getObject("kit_id")).thenReturn(null);
    when(rs.getString("badge_type")).thenReturn("PROFILE");
    when(rs.getString("theme")).thenReturn("LIGHT");
    when(rs.getString("period")).thenReturn("30d");
    when(rs.getString("config_json")).thenReturn("{}");
    when(rs.getBoolean("published")).thenReturn(false);
    when(rs.getLong("version")).thenReturn(0L);
    when(rs.getLong("load_count")).thenReturn(0L);
    when(rs.getLong("click_count")).thenReturn(0L);
    when(rs.getTimestamp("created_at")).thenReturn(null);
    when(rs.getTimestamp("updated_at")).thenReturn(null);
    BadgeRecord row = BadgeJdbcRepository.mapRow(rs, 0);
    assertThat(row.repositoryId()).isNull();
    assertThat(row.kitId()).isNull();
    assertThat(row.createdAt()).isEqualTo(Instant.EPOCH);
  }
}
