package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

@SuppressWarnings("unchecked")
class CollectionRequestJdbcRepositoryTest {

  private static final LocalDate DATE = LocalDate.parse("2026-06-01");
  private static final UUID PUBLIC = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
  private static final UUID TASK = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
  private static final UUID ATTEMPT = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");

  JdbcTemplate jdbc;
  CollectionRequestJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    repo = new CollectionRequestJdbcRepository(jdbc);
    doReturn(1).when(jdbc).update(anyString(), any(Object[].class));
  }

  @Test
  void discoveryAndCredentialRefs() {
    when(jdbc.queryForList(contains("GROUP BY r.owner_id"), eq(Long.class)))
        .thenReturn(List.of(1L));
    assertThat(repo.discoverySeedRepositoryIds()).containsExactly(1L);
    when(jdbc.queryForList(contains("ORDER BY ref"), eq(String.class))).thenReturn(List.of("a"));
    assertThat(repo.activeCredentialRefs()).containsExactly("a");
  }

  @Test
  void advisoryAndDiscoveryQueries() {
    when(jdbc.queryForObject(contains("pg_advisory"), eq(Object.class), eq("key"))).thenReturn(1);
    repo.advisoryLock("key");
    Map<String, Object> row = Map.of("id", 9L);
    when(jdbc.queryForList(contains("repository_id IS NULL"), eq("ref"))).thenReturn(List.of(row));
    assertThat(repo.activeCredentialDiscovery("ref")).containsExactly(row);
    when(jdbc.queryForObject(contains("DISCOVER_REPOSITORIES"), eq(Long.class), eq(9L)))
        .thenReturn(2L);
    assertThat(repo.countDiscoverTasks(9L)).isEqualTo(2L);
    when(jdbc.queryForList(contains("CHECK_GITHUB_ACCESS"), eq("ref"))).thenReturn(List.of(row));
    assertThat(repo.activeCredentialAccessCheck("ref")).containsExactly(row);
  }

  @Test
  void insertsDispatchesAndCancels() {
    when(jdbc.queryForObject(
            contains("INSERT INTO collection_request"), eq(Long.class), any(Object[].class)))
        .thenReturn(10L);
    assertThat(repo.insertCredentialRequest(PUBLIC, DATE, "ref")).isEqualTo(10L);
    when(jdbc.queryForObject(
            contains("DISCOVER_REPOSITORIES"), eq(Long.class), any(Object[].class)))
        .thenReturn(11L);
    assertThat(
            repo.insertDiscoverTask(
                TASK, 10L, "t", "{}", "{}", 1L, ATTEMPT, UUID.randomUUID(), "ref"))
        .isEqualTo(11L);
    when(jdbc.queryForObject(contains("CHECK_GITHUB_ACCESS"), eq(Long.class), any(Object[].class)))
        .thenReturn(12L);
    assertThat(
            repo.insertAccessCheckTask(
                TASK, 10L, "owner", "{}", "{}", 1L, ATTEMPT, UUID.randomUUID(), "ref"))
        .isEqualTo(12L);
    repo.insertAttempt(ATTEMPT, 11L, 3L);
    repo.insertDispatch(ATTEMPT, "http://node", "{}", Instant.EPOCH);
    repo.insertDispatchForNode(ATTEMPT, 3L, "{}", Instant.EPOCH);
    when(jdbc.queryForObject(contains("d.payload::text"), eq(String.class), eq(10L)))
        .thenReturn("{}");
    assertThat(repo.firstDispatchPayload(10L)).isEqualTo("{}");
    when(jdbc.queryForObject(
            contains("node_id FROM collection_attempt"), eq(Long.class), eq(ATTEMPT)))
        .thenReturn(4L);
    assertThat(repo.nodeIdForAttempt(ATTEMPT)).isEqualTo(4L);
    repo.cancelTask(1L);
    repo.cancelAttempt(ATTEMPT);
    repo.blockDispatch(ATTEMPT, "BLOCKED");
    repo.cancelRequestIfIdle(10L);
    verify(jdbc, atLeastOnce()).update(anyString(), any(Object[].class));
  }

  @Test
  void searchHelpersAndFlags() {
    when(jdbc.query(contains("search_run"), any(RowMapper.class), eq(42L), eq(DATE), eq(DATE)))
        .thenReturn(List.of(DATE));
    assertThat(repo.incompatibleSearchTipDates(42L, DATE, DATE)).containsExactly(DATE);

    when(jdbc.queryForObject(contains("sort_mode"), eq(Boolean.class), eq(3L), eq(DATE)))
        .thenReturn(Boolean.TRUE);
    assertThat(repo.needsStarsRepair(3L, DATE)).isTrue();

    when(jdbc.queryForList(contains("SEARCH_QUERY"), eq(Long.class), anyString(), anyString()))
        .thenReturn(List.of(9L));
    assertThat(repo.searchTaskRequestIds(3L)).containsExactly(9L);

    when(jdbc.queryForObject(contains("public_search_enabled"), eq(Boolean.class), eq(3L)))
        .thenReturn(Boolean.TRUE);
    when(jdbc.queryForObject(contains("public_topics_enabled"), eq(Boolean.class), eq(42L)))
        .thenReturn(Boolean.FALSE);
    assertThat(repo.searchPublic(3L)).isTrue();
    assertThat(repo.topicsPublic(42L)).isFalse();

    when(jdbc.queryForObject(contains("endpoint FROM collector_node"), eq(String.class), eq(5L)))
        .thenReturn("http://node");
    assertThat(repo.nodeEndpoint(5L)).isEqualTo("http://node");
  }
}
