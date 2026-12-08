package com.kholodilin.repogrowth.common.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.model.northstar.NorthstarContributorDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarGrowthEvent;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarPathSnapshot;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarRankDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarReferrerSnapshot;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarRepoSpec;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarStatsDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarTrafficDay;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.simple.JdbcClient;

class NorthstarSeedRepositoryTest {

  private JdbcClient jdbc;
  private JdbcClient.StatementSpec statement;
  private NorthstarSeedRepository repository;
  private final AtomicReference<String> lastSql = new AtomicReference<>("");
  private final List<String> sqlCalls = new ArrayList<>();

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcClient.class);
    statement = mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
    repository = new NorthstarSeedRepository(jdbc);
    when(jdbc.sql(anyString()))
        .thenAnswer(invocation -> {
          String sql = invocation.getArgument(0, String.class);
          lastSql.set(sql);
          sqlCalls.add(sql);
          return statement;
        });
    when(statement.param(anyString(), any())).thenReturn(statement);
    when(statement.update()).thenReturn(1);
  }

  @Test
  void upsertOwnerUsesGithubOwnerInsertConflict() {
    JdbcClient.MappedQuerySpec<Long> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Long.class)).thenReturn(mapped);
    when(mapped.single()).thenReturn(42L);

    assertThat(repository.upsertOwner(90_042L, "northstar")).isEqualTo(42L);
    assertThat(lastSql.get()).contains("INSERT INTO github_owner");
    verify(statement).param("githubId", 90_042L);
    verify(statement).param("login", "northstar");
  }

  @Test
  void upsertRepositoryInsertsWhenNoExistingRows() {
    stubOptionalLookups(Optional.empty(), Optional.empty());
    JdbcClient.MappedQuerySpec<Long> insertMapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Long.class))
        .thenAnswer(invocation -> {
          if (lastSql.get().contains("RETURNING id")) {
            when(insertMapped.single()).thenReturn(1001L);
            return insertMapped;
          }
          JdbcClient.MappedQuerySpec<Long> select = mock(JdbcClient.MappedQuerySpec.class);
          when(select.optional()).thenReturn(Optional.empty());
          return select;
        });

    long id =
        repository.upsertRepository(
            7L,
            new NorthstarRepoSpec(
                91_001L, "northstar", "pulse-board", false, "Java", 240, 24, 20, 1, List.of("a")),
            Instant.parse("2026-12-01T12:00:00Z"));

    assertThat(id).isEqualTo(1001L);
    assertThat(sqlCalls.stream().anyMatch(sql -> sql.startsWith("INSERT INTO repository (")))
        .isTrue();
    assertThat(
            sqlCalls.stream().filter(sql -> sql.contains("INSERT INTO repository_daily_")).count())
        .isZero();
  }

  @Test
  void upsertRepositoryAdoptsByOwnerNameWhenGithubMissing() {
    when(statement.query(Long.class))
        .thenAnswer(invocation -> {
          JdbcClient.MappedQuerySpec<Long> mapped = mock(JdbcClient.MappedQuerySpec.class);
          String sql = lastSql.get();
          if (sql.contains("WHERE github_id = :githubId")) {
            when(mapped.optional()).thenReturn(Optional.empty());
          } else if (sql.contains("owner_id = :ownerId")) {
            when(mapped.optional()).thenReturn(Optional.of(2_002L));
          } else {
            when(mapped.optional()).thenReturn(Optional.empty());
          }
          return mapped;
        });

    long id =
        repository.upsertRepository(
            7L,
            new NorthstarRepoSpec(
                91_001L, "northstar", "pulse-board", false, "Java", 240, 24, 20, 1, List.of("a")),
            Instant.parse("2026-12-01T12:00:00Z"));

    assertThat(id).isEqualTo(2_002L);
    assertThat(sqlCalls.stream().anyMatch(sql -> sql.contains("UPDATE repository SET"))).isTrue();
    assertThat(sqlCalls.stream().anyMatch(sql -> sql.startsWith("INSERT INTO repository (")))
        .isFalse();
  }

  @Test
  void upsertRepositoryRenamesDuplicateThenUpdatesGithubRow() {
    when(statement.query(Long.class))
        .thenAnswer(invocation -> {
          JdbcClient.MappedQuerySpec<Long> mapped = mock(JdbcClient.MappedQuerySpec.class);
          String sql = lastSql.get();
          if (sql.contains("WHERE github_id = :githubId")) {
            when(mapped.optional()).thenReturn(Optional.of(2_001L));
          } else if (sql.contains("owner_id = :ownerId")) {
            when(mapped.optional()).thenReturn(Optional.of(2_002L));
          } else {
            when(mapped.optional()).thenReturn(Optional.empty());
          }
          return mapped;
        });

    long id =
        repository.upsertRepository(
            7L,
            new NorthstarRepoSpec(
                91_001L, "orbit", "beacon", false, "Go", 42, 4, 3, 1, List.of("ops")),
            Instant.parse("2026-12-01T12:00:00Z"));

    assertThat(id).isEqualTo(2_001L);
    assertThat(sqlCalls.stream().anyMatch(sql -> sql.contains("name = :tempName"))).isTrue();
    verify(statement).param("tempName", "beacon-seed-dup-2002");
  }

  @Test
  void publishAndMetricStatementsUseExactTables() {
    LocalDate day = LocalDate.of(2026, 12, 1);
    Instant at = Instant.parse("2026-12-01T10:15:00Z");
    repository.publishAndTrack(9L, true, at);
    repository.upsertTrafficDay(9L, new NorthstarTrafficDay(day, 40, 16, 2, 1));
    repository.upsertStatsDay(9L, new NorthstarStatsDay(day, 10, 4, 2, 1, 1));
    repository.upsertReferrerSnapshot(
        9L, new NorthstarReferrerSnapshot(day, at, "github.com", 40, 20));
    repository.upsertPathSnapshot(
        9L,
        new NorthstarPathSnapshot(day, at, "/northstar/pulse-board", "pulse-board", 50, 22, false));
    repository.insertGrowthEvent(
        9L,
        new NorthstarGrowthEvent(
            at, "PROMOTION", "DEVTO_ARTICLE", "title", "desc", "https://x", "MANUAL", "ext"));

    ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
    verify(jdbc, times(6)).sql(sqlCaptor.capture());
    List<String> sql = sqlCaptor.getAllValues();
    assertThat(sql.get(0)).contains("public_dashboard_enabled = :publish");
    assertThat(sql.get(1)).contains("INSERT INTO traffic_daily");
    assertThat(sql.get(2)).contains("INSERT INTO repository_daily_stats");
    assertThat(sql.get(3)).contains("INSERT INTO traffic_referrer_snapshot");
    assertThat(sql.get(4)).contains("INSERT INTO traffic_path_snapshot");
    assertThat(sql.get(5)).contains("INSERT INTO growth_event");
  }

  @Test
  void searchAndTopicUpsertsReuseExistingDefinitions() {
    when(statement.query(Long.class))
        .thenAnswer(invocation -> {
          JdbcClient.MappedQuerySpec<Long> mapped = mock(JdbcClient.MappedQuerySpec.class);
          when(mapped.optional()).thenReturn(Optional.of(5_001L));
          return mapped;
        });

    assertThat(repository.upsertSearchQuery(9L, "Primary", "java stars:>10")).isEqualTo(5_001L);
    assertThat(repository.upsertTopicWatch(9L, "metrics", "Java")).isEqualTo(5_001L);
    assertThat(sqlCalls.stream().anyMatch(sql -> sql.contains("UPDATE search_query SET"))).isTrue();
    assertThat(sqlCalls.stream().anyMatch(sql -> sql.contains("UPDATE topic_watch SET"))).isTrue();
  }

  @Test
  void rankDaysTargetSearchRunOrTopicRunTables() {
    LocalDate day = LocalDate.of(2026, 12, 1);
    NorthstarRankDay rank =
        new NorthstarRankDay(day, Instant.parse("2026-12-01T09:30:00Z"), 100, 12);
    repository.upsertRankDay(9L, 701L, false, rank);
    repository.upsertRankDay(9L, 801L, true, rank);
    assertThat(sqlCalls.get(0)).contains("INSERT INTO search_run");
    assertThat(sqlCalls.get(0)).contains("search_query_id");
    assertThat(sqlCalls.get(1)).contains("INSERT INTO topic_run");
    assertThat(sqlCalls.get(1)).contains("topic_watch_id");
  }

  @Test
  void replaceContributorDayDeletesAndReinsertsLogins() {
    repository.replaceContributorDay(
        9L,
        new NorthstarContributorDay(
            LocalDate.of(2026, 12, 1), 2, List.of("contrib-1", "contrib-2")));
    assertThat(sqlCalls.get(0)).contains("contributor_logins_collected = TRUE");
    assertThat(sqlCalls.get(1)).contains("DELETE FROM repository_daily_contributor_login");
    assertThat(sqlCalls.get(2)).contains("INSERT INTO repository_daily_contributor_login");
    assertThat(sqlCalls.get(3)).contains("INSERT INTO repository_daily_contributor_login");
  }

  private void stubOptionalLookups(Optional<Long> byGithub, Optional<Long> byOwnerName) {
    when(statement.query(Long.class))
        .thenAnswer(invocation -> {
          JdbcClient.MappedQuerySpec<Long> mapped = mock(JdbcClient.MappedQuerySpec.class);
          String sql = lastSql.get();
          if (sql.contains("WHERE github_id = :githubId")) {
            when(mapped.optional()).thenReturn(byGithub);
          } else if (sql.contains("owner_id = :ownerId")) {
            when(mapped.optional()).thenReturn(byOwnerName);
          } else if (sql.contains("RETURNING id")) {
            when(mapped.single()).thenReturn(1001L);
          } else {
            when(mapped.optional()).thenReturn(Optional.empty());
          }
          return mapped;
        });
  }
}
