package com.kholodilin.repogrowth.search.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.search.model.SearchRun;
import com.kholodilin.repogrowth.search.model.SearchRunStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

@SuppressWarnings("unchecked")
class SearchRunJdbcRepositoryTest {
  JdbcClient jdbc;
  JdbcClient.StatementSpec statement;
  SearchRunJdbcRepository repo;
  AtomicReference<String> lastSql = new AtomicReference<>("");
  List<String> sqlCalls = new ArrayList<>();
  SearchRun ready =
      new SearchRun(
          1L,
          2L,
          3L,
          LocalDate.parse("2026-06-01"),
          SearchRunStatus.READY,
          0,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null);

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcClient.class);
    statement = mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
    repo = new SearchRunJdbcRepository(jdbc);
    when(jdbc.sql(anyString()))
        .thenAnswer(invocation -> {
          String sql = invocation.getArgument(0, String.class);
          lastSql.set(sql);
          sqlCalls.add(sql);
          return statement;
        });
    when(statement.update()).thenReturn(1);
  }

  @Test
  void insertIgnoreWritesReadyStatus() {
    repo.insertIgnore(2, 3, LocalDate.parse("2026-06-01"));
    assertThat(lastSql.get()).contains("INSERT INTO search_run").contains("'READY'");
    verify(statement).param("searchQueryId", 2L);
    verify(statement).param("repositoryId", 3L);
    verify(statement).param("businessDate", LocalDate.parse("2026-06-01"));
    verify(statement).update();
  }

  @Test
  void claimTransitionsReadyToRunning() {
    JdbcClient.MappedQuerySpec<SearchRun> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<SearchRun>>any())).thenReturn(mapped);
    when(mapped.optional()).thenReturn(Optional.of(ready));

    assertThat(repo.claim("worker-a", Duration.ofSeconds(5))).contains(ready);
    assertThat(lastSql.get())
        .contains("status = 'RUNNING'")
        .contains("status IN ('READY', 'RETRY')");
    verify(statement).param("workerId", "worker-a");
    verify(statement).param("leaseSeconds", 5L);
  }

  @Test
  void markSuccessWritesSuccessStatusAndSortMode() {
    repo.markSuccess(1, 10, 2, "best_match");
    assertThat(lastSql.get()).contains("status = 'SUCCESS'").contains("sort_mode = :sortMode");
    verify(statement).param("id", 1L);
    verify(statement).param("totalCount", 10);
    verify(statement).param("position", 2);
    verify(statement).param("sortMode", "best_match");
    verify(statement).update();
  }

  @Test
  void markRetryWritesRetryStatusAndError() {
    Instant next = Instant.parse("2026-06-01T13:00:00Z");
    repo.markRetry(1, next, "RATE", "slow");
    assertThat(lastSql.get()).contains("status = 'RETRY'");
    verify(statement).param("id", 1L);
    verify(statement).param("errorCode", "RATE");
    verify(statement).param("errorMessage", "slow");
    verify(statement).update();
  }

  @Test
  void markFailedWritesFailedStatus() {
    repo.markFailed(1, "RATE", "slow");
    assertThat(lastSql.get()).contains("status = 'FAILED'");
    verify(statement).param("id", 1L);
    verify(statement).param("errorCode", "RATE");
    verify(statement).param("errorMessage", "slow");
    verify(statement).update();
  }

  @Test
  void markEnrichmentUpdatesEnrichmentStatusOnly() {
    repo.markEnrichment(1, "SUCCESS");
    assertThat(lastSql.get())
        .contains("enrichment_status = :enrichmentStatus")
        .doesNotContain("status = '");
    verify(statement).param("id", 1L);
    verify(statement).param("enrichmentStatus", "SUCCESS");
    verify(statement).update();
  }

  @Test
  void updateSnapshotScopeBindsObservedAtAndPublicFlag() {
    Instant at = Instant.parse("2026-06-01T14:00:00Z");
    repo.updateSnapshotScope(1, at, true);
    assertThat(lastSql.get())
        .contains("snapshot_at = :observedAt")
        .contains("public_scope_verified = :publicScopeVerified");
    verify(statement).param("id", 1L);
    verify(statement).param("publicScopeVerified", true);
    verify(statement).update();
  }

  @Test
  void upsertFailedInsertsFailedStatus() {
    repo.upsertFailed(2, 3, LocalDate.parse("2026-06-01"), "ERR", "boom");
    assertThat(lastSql.get())
        .contains("INSERT INTO search_run")
        .contains("'FAILED'")
        .contains("status='FAILED'");
    verify(statement).param("searchQueryId", 2L);
    verify(statement).param("repositoryId", 3L);
    verify(statement).param("businessDate", LocalDate.parse("2026-06-01"));
    verify(statement).param("errorCode", "ERR");
    verify(statement).param("errorMessage", "boom");
    verify(statement).update();
  }

  @Test
  void requeueCompletedReturnsToReady() {
    repo.requeueCompleted(1);
    assertThat(lastSql.get())
        .contains("status = 'READY'")
        .contains("status IN ('SUCCESS', 'FAILED')");
    verify(statement).param("id", 1L);
    verify(statement).update();
  }

  @Test
  void releaseClaimRestoresStatus() {
    repo.releaseClaim(1, SearchRunStatus.READY);
    assertThat(lastSql.get()).contains("status = :status");
    verify(statement).param("status", "READY");
    verify(statement).param("id", 1L);
    verify(statement).update();
  }

  @Test
  void findersQueryByIdentity() {
    JdbcClient.MappedQuerySpec<SearchRun> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<SearchRun>>any())).thenReturn(mapped);
    when(mapped.optional()).thenReturn(Optional.of(ready));
    when(mapped.list()).thenReturn(List.of(ready));

    assertThat(repo.find(2, LocalDate.parse("2026-06-01"))).contains(ready);
    assertThat(lastSql.get()).contains("search_query_id = :searchQueryId");
    assertThat(repo.findById(1)).contains(ready);
    assertThat(repo.snapshots(2)).containsExactly(ready);
    assertThat(repo.latest(2)).contains(ready);
  }
}
