package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.model.ActiveCollectionRequestRef;
import com.kholodilin.repogrowth.collection.model.ExistingCollectionRequest;
import com.kholodilin.repogrowth.collection.model.LatestCollectionTask;
import com.kholodilin.repogrowth.collection.model.OpenCollectionTask;
import com.kholodilin.repogrowth.collection.model.RepositoryWithOwner;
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
    when(jdbc.query(contains("repository_id IS NULL"), any(RowMapper.class), eq("ref")))
        .thenReturn(List.of(new ActiveCollectionRequestRef(9L, PUBLIC)));
    assertThat(repo.activeCredentialDiscovery("ref"))
        .containsExactly(new ActiveCollectionRequestRef(9L, PUBLIC));
    when(jdbc.queryForObject(contains("DISCOVER_REPOSITORIES"), eq(Long.class), eq(9L)))
        .thenReturn(2L);
    assertThat(repo.countDiscoverTasks(9L)).isEqualTo(2L);
    Map<String, Object> accessRow = Map.of("id", 9L);
    when(jdbc.queryForList(contains("CHECK_GITHUB_ACCESS"), eq("ref")))
        .thenReturn(List.of(accessRow));
    assertThat(repo.activeCredentialAccessCheck("ref")).containsExactly(accessRow);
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

  @Test
  void repositoryWithOwnerMapsTypedRow() throws Exception {
    java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
    when(rs.getLong("id")).thenReturn(5L);
    when(rs.getLong("github_id")).thenReturn(202L);
    when(rs.getString("name")).thenReturn("repo");
    when(rs.getString("owner_login")).thenReturn("owner");
    when(jdbc.query(contains("o.login AS owner_login"), any(RowMapper.class), eq(5L)))
        .thenAnswer(
            inv -> List.of(((RowMapper<RepositoryWithOwner>) inv.getArgument(1)).mapRow(rs, 0)));
    assertThat(repo.repositoryWithOwner(5L))
        .contains(new RepositoryWithOwner(5L, 202L, "repo", "owner"));

    when(jdbc.query(contains("o.login AS owner_login"), any(RowMapper.class), eq(6L)))
        .thenReturn(List.of());
    assertThat(repo.repositoryWithOwner(6L)).isEmpty();
  }

  @Test
  void existingRequestMapsTypedRowAndPreservesNullTrigger() throws Exception {
    java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
    when(rs.getLong("id")).thenReturn(9L);
    when(rs.getObject("public_id", UUID.class)).thenReturn(PUBLIC);
    when(rs.getObject("business_date", LocalDate.class)).thenReturn(DATE);
    when(rs.getString("state")).thenReturn("ACTIVE");
    when(rs.getString("trigger_key")).thenReturn(null);
    when(jdbc.query(
            contains("FROM collection_request WHERE repository_id=?"),
            any(RowMapper.class),
            eq(5L),
            isNull(),
            isNull(),
            isNull()))
        .thenAnswer(inv ->
            List.of(((RowMapper<ExistingCollectionRequest>) inv.getArgument(1)).mapRow(rs, 0)));
    var existing = repo.existingRequest(5L, null).orElseThrow();
    assertThat(existing).isEqualTo(new ExistingCollectionRequest(9L, PUBLIC, DATE, "ACTIVE", null));
    assertThat(existing.isActive()).isTrue();
    assertThat(existing.matchesTrigger(null)).isFalse();
    assertThat(existing.matchesTrigger("manual")).isFalse();
    assertThat(
            new ExistingCollectionRequest(1L, PUBLIC, DATE, "COMPLETED", "manual")
                .matchesTrigger("manual"))
        .isTrue();

    when(jdbc.query(
            contains("FROM collection_request WHERE repository_id=?"),
            any(RowMapper.class),
            eq(6L),
            eq("x"),
            eq("x"),
            eq("x")))
        .thenReturn(List.of());
    assertThat(repo.existingRequest(6L, "x")).isEmpty();
  }

  @Test
  void hasLiveInFlightWorkUsesDispatchDeadline() {
    when(jdbc.queryForObject(
            contains("d.deadline_at>clock_timestamp()"), eq(Boolean.class), eq(9L)))
        .thenReturn(Boolean.TRUE);
    assertThat(repo.hasLiveInFlightWork(9L)).isTrue();
    when(jdbc.queryForObject(
            contains("d.deadline_at>clock_timestamp()"), eq(Boolean.class), eq(9L)))
        .thenReturn(Boolean.FALSE);
    assertThat(repo.hasLiveInFlightWork(9L)).isFalse();
  }

  @Test
  void forceCancelRequestUpdatesActiveRow() {
    when(jdbc.update(contains("state='CANCELLED'"), eq(9L))).thenReturn(1);
    repo.forceCancelRequest(9L);
    verify(jdbc).update(contains("state='CANCELLED'"), eq(9L));
  }

  @Test
  void latestTaskPrefersOpenRowsAndMapsAuthorization() throws Exception {
    UUID context = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");
    java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
    when(rs.getLong("id")).thenReturn(4L);
    when(rs.getString("state")).thenReturn("ACCEPTED");
    when(rs.getObject("current_attempt_id", UUID.class)).thenReturn(ATTEMPT);
    when(rs.getObject("authorization_context", UUID.class)).thenReturn(context);
    when(jdbc.query(
            contains("ORDER BY CASE WHEN state IN"),
            any(RowMapper.class),
            eq(99L),
            eq("TRAFFIC"),
            eq("repository")))
        .thenAnswer(
            inv -> List.of(((RowMapper<LatestCollectionTask>) inv.getArgument(1)).mapRow(rs, 0)));
    assertThat(repo.latestTask(99L, "TRAFFIC", "repository"))
        .contains(new LatestCollectionTask(4L, "ACCEPTED", ATTEMPT, context));

    when(jdbc.query(
            contains("ORDER BY CASE WHEN state IN"),
            any(RowMapper.class),
            eq(100L),
            eq("STATS"),
            eq("repository")))
        .thenReturn(List.of());
    assertThat(repo.latestTask(100L, "STATS", "repository")).isEmpty();
  }

  @Test
  void openTasksForRepositoryMapsAttemptIds() throws Exception {
    java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
    when(rs.getLong("id")).thenReturn(11L);
    when(rs.getObject("current_attempt_id", UUID.class)).thenReturn(ATTEMPT);
    when(jdbc.query(contains("FROM collection_task"), any(RowMapper.class), eq(8L)))
        .thenAnswer(
            inv -> List.of(((RowMapper<OpenCollectionTask>) inv.getArgument(1)).mapRow(rs, 0)));
    assertThat(repo.openTasksForRepository(8L))
        .containsExactly(new OpenCollectionTask(11L, ATTEMPT));
  }
}
