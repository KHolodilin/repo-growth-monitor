package com.kholodilin.repogrowth.catalog.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.PublishedOwnerDirectoryRow;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class PublicHtmlJdbcRepositoryTest {

  @Test
  void gateSqlAndScopedRepositoryIds() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    try (MockedConstruction<NamedParameterJdbcTemplate> named =
        mockConstruction(
            NamedParameterJdbcTemplate.class,
            (mock, context) ->
                when(mock.queryForList(anyString(), anyMap(), eq(Long.class)))
                    .thenReturn(List.of(13L, 14L)))) {
      PublicHtmlJdbcRepository repo =
          new PublicHtmlJdbcRepository(jdbc, new NamedParameterJdbcTemplate(jdbc));
      assertThat(repo.gateSql())
          .contains("public_dashboard_enabled")
          .contains("visibility='PUBLIC'")
          .contains("visibility_verified_at")
          .doesNotContain("SELECT *");
      assertThat(repo.scopedRepositoryIds(9L, null, "public_traffic_enabled", 1000L))
          .containsExactly(13L, 14L);
      NamedParameterJdbcTemplate sql = named.constructed().getFirst();
      ArgumentCaptor<String> query = ArgumentCaptor.forClass(String.class);
      @SuppressWarnings("unchecked")
      ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
      verify(sql).queryForList(query.capture(), params.capture(), eq(Long.class));
      assertThat(query.getValue())
          .contains("public_traffic_enabled")
          .contains("FROM repository")
          .contains(":owner")
          .contains("ORDER BY r.id");
      assertThat(params.getValue().get("owner")).isEqualTo(9L);
      assertThat(params.getValue().get("repository")).isNull();
      assertThat(params.getValue().get("age")).isEqualTo(1000L);
    }
  }

  @Test
  void parentDefinitionOrRunBuildsDefinitionAndRunQueries() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForList(anyString(), eq(55L)))
        .thenReturn(List.of(Map.of("repository_id", 13L, "definition", 55L)));
    try (MockedConstruction<NamedParameterJdbcTemplate> ignored =
        mockConstruction(NamedParameterJdbcTemplate.class)) {
      PublicHtmlJdbcRepository repo =
          new PublicHtmlJdbcRepository(jdbc, new NamedParameterJdbcTemplate(jdbc));
      assertThat(repo.parentDefinitionOrRun(false, 55L, false)).hasSize(1);
      assertThat(repo.parentDefinitionOrRun(true, 55L, false)).hasSize(1);
      assertThat(repo.parentDefinitionOrRun(false, 55L, true)).hasSize(1);
      assertThat(repo.parentDefinitionOrRun(true, 55L, true)).hasSize(1);
      verify(jdbc, org.mockito.Mockito.atLeastOnce())
          .queryForList(org.mockito.ArgumentMatchers.contains("FROM search_query"), eq(55L));
      verify(jdbc, org.mockito.Mockito.atLeastOnce())
          .queryForList(org.mockito.ArgumentMatchers.contains("FROM topic_watch"), eq(55L));
      verify(jdbc, org.mockito.Mockito.atLeastOnce())
          .queryForList(org.mockito.ArgumentMatchers.contains("FROM search_run"), eq(55L));
      verify(jdbc, org.mockito.Mockito.atLeastOnce())
          .queryForList(org.mockito.ArgumentMatchers.contains("FROM topic_run"), eq(55L));
    }
  }

  @Test
  void topicWatchAndOwnersDirectoryDelegateToNamedJdbc() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    List<Map<String, Object>> topicRows = List.of(Map.of("id", 7L));
    java.sql.ResultSet ownerRs = mock(java.sql.ResultSet.class);
    PublishedOwnerDirectoryRow expectedOwner =
        new PublishedOwnerDirectoryRow(
            1L, "acme", "USER", "/acme", 2L, 11L, null, 3L, true, null, false);
    try (MockedConstruction<NamedParameterJdbcTemplate> named =
        mockConstruction(
            NamedParameterJdbcTemplate.class,
            (mock, context) -> {
              when(mock.queryForList(
                      org.mockito.ArgumentMatchers.contains("topic_watch"), anyMap()))
                  .thenReturn(topicRows);
              when(mock.query(
                      org.mockito.ArgumentMatchers.contains("WITH published"),
                      anyMap(),
                      org.mockito.ArgumentMatchers.<RowMapper<PublishedOwnerDirectoryRow>>any()))
                  .thenAnswer(inv ->
                      List.of(
                          inv.<RowMapper<PublishedOwnerDirectoryRow>>getArgument(2)
                              .mapRow(ownerRs, 0)));
            })) {
      mapOwnerRow(ownerRs);
      PublicHtmlJdbcRepository repo =
          new PublicHtmlJdbcRepository(jdbc, new NamedParameterJdbcTemplate(jdbc));
      assertThat(repo.topicWatchByTopic(List.of(13L), "java")).isEqualTo(topicRows);
      assertThat(repo.ownersDirectory("login", "asc", 0, 10, 5000L, Set.of("admin")))
          .containsExactly(expectedOwner);
      assertThat(named.constructed()).hasSize(1);
    }
  }

  private static void mapOwnerRow(java.sql.ResultSet rs) {
    try {
      when(rs.getLong("ownerId")).thenReturn(1L);
      when(rs.getString("login")).thenReturn("acme");
      when(rs.getString("type")).thenReturn("USER");
      when(rs.getString("canonicalPath")).thenReturn("/acme");
      when(rs.getLong("repositories")).thenReturn(2L);
      when(rs.getObject("stars", Long.class)).thenReturn(11L);
      when(rs.getObject("forks", Long.class)).thenReturn(null);
      when(rs.getObject("watchers", Long.class)).thenReturn(3L);
      when(rs.getObject("complete", Boolean.class)).thenReturn(true);
      when(rs.getObject("contributors", Long.class)).thenReturn(null);
      when(rs.getObject("contributorsComplete", Boolean.class)).thenReturn(false);
    } catch (java.sql.SQLException e) {
      throw new IllegalStateException(e);
    }
  }
}
