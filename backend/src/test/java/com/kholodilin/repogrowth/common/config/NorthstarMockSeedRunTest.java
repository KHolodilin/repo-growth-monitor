package com.kholodilin.repogrowth.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.simple.JdbcClient;

class NorthstarMockSeedRunTest {

  private static final int RICH_REPOSITORY_COUNT = 71;
  private static final int TRAFFIC_DAYS = NorthstarMockSeed.TRAFFIC_DAYS;

  @Test
  void runExecutesFullSeedPipelineAgainstJdbc() {
    SeedJdbc jdbc = SeedJdbc.forFreshInstall();
    Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
    NorthstarMockSeed seed = new NorthstarMockSeed(jdbc.client(), clock);
    seed.run(new DefaultApplicationArguments(new String[0]));

    ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
    verify(jdbc.client(), atLeast(500)).sql(sqlCaptor.capture());
    List<String> sqlCalls = sqlCaptor.getAllValues();

    assertThat(sqlCalls.stream().filter(sql -> sql.contains("INSERT INTO traffic_daily")))
        .hasSize(RICH_REPOSITORY_COUNT * TRAFFIC_DAYS);
    assertThat(sqlCalls.stream().filter(sql -> sql.contains("INSERT INTO repository_daily_stats")))
        .hasSize(RICH_REPOSITORY_COUNT * TRAFFIC_DAYS);
    assertThat(sqlCalls.stream().filter(sql -> sql.contains("traffic_referrer_snapshot")))
        .hasSizeGreaterThan(RICH_REPOSITORY_COUNT * TRAFFIC_DAYS);
    assertThat(sqlCalls.stream().filter(sql -> sql.contains("traffic_path_snapshot")))
        .hasSizeGreaterThan(RICH_REPOSITORY_COUNT * TRAFFIC_DAYS);
    assertThat(sqlCalls.stream().filter(sql -> sql.contains("INSERT INTO growth_event")))
        .hasSizeGreaterThan(RICH_REPOSITORY_COUNT * 7);
    assertThat(sqlCalls.stream().filter(sql -> sql.contains("INSERT INTO search_run")))
        .hasSize(RICH_REPOSITORY_COUNT * 2 * TRAFFIC_DAYS);
    assertThat(sqlCalls.stream().filter(sql -> sql.contains("INSERT INTO topic_run")))
        .hasSizeGreaterThan(RICH_REPOSITORY_COUNT * 5 * TRAFFIC_DAYS);
    assertThat(sqlCalls.stream().filter(sql -> sql.contains("INSERT INTO repository_topics")))
        .hasSizeGreaterThan(RICH_REPOSITORY_COUNT * 2);

    assertThat(jdbc.ownerInserts()).isGreaterThan(30);
    assertThat(jdbc.repositoryInserts()).isGreaterThan(50);
    assertThat(jdbc.updateInvocations()).isGreaterThan(RICH_REPOSITORY_COUNT * TRAFFIC_DAYS);
    assertThat(jdbc.boundParamValues("visibility")).contains("PRIVATE", "PUBLIC");
    assertThat(jdbc.boundParamValues("contributors")).contains(8);
    assertThat(jdbc.boundParamValues("views"))
        .contains(NorthstarMockSeed.viewsFor(0, 0), NorthstarMockSeed.viewsFor(0, 29));
  }

  @Test
  void runAdoptsExistingRepositoryRowsAndReusesSearchAndTopicDefinitions() {
    SeedJdbc jdbc = SeedJdbc.forExistingMetadata();
    Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
    new NorthstarMockSeed(jdbc.client(), clock).run(new DefaultApplicationArguments(new String[0]));

    verify(jdbc.client(), atLeastOnce()).sql(anyString());
    assertThat(jdbc.repositoryUpdates()).isGreaterThan(0);
    assertThat(jdbc.searchQueryUpdates()).isGreaterThan(0);
    assertThat(jdbc.topicWatchUpdates()).isGreaterThan(0);
    assertThat(jdbc.repositoryRenames()).isGreaterThan(0);
    assertThat(jdbc.boundParamValues("name")).contains("pulse-board");
  }

  /** Stateful JdbcClient stub for {@link NorthstarMockSeed}. */
  static final class SeedJdbc {
    private final JdbcClient jdbc;
    private final JdbcClient.StatementSpec statement;
    private final AtomicLong nextId = new AtomicLong(1_000);
    private final AtomicReference<String> lastSql = new AtomicReference<>("");
    private final Map<String, List<Object>> boundParams = new LinkedHashMap<>();
    private final List<Map<String, Object>> currentBatch = new ArrayList<>();
    private long ownerInserts;
    private long repositoryInserts;
    private long repositoryUpdates;
    private long searchQueryUpdates;
    private long topicWatchUpdates;
    private long repositoryRenames;
    private long updateInvocations;
    private final boolean seedExisting;

    private SeedJdbc(boolean seedExisting) {
      this.seedExisting = seedExisting;
      jdbc = mock(JdbcClient.class);
      statement = mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
      when(jdbc.sql(anyString()))
          .thenAnswer(invocation -> {
            String sql = invocation.getArgument(0, String.class);
            lastSql.set(sql.replaceAll("\\s+", " ").trim());
            currentBatch.clear();
            if (sql.contains("INSERT INTO github_owner")) {
              ownerInserts++;
            }
            if (sql.contains("INSERT INTO repository") && !sql.contains("repository_topics")) {
              repositoryInserts++;
            }
            if (sql.contains("UPDATE repository SET") && sql.contains("github_id =")) {
              repositoryUpdates++;
            }
            if (sql.contains("UPDATE search_query SET")) {
              searchQueryUpdates++;
            }
            if (sql.contains("UPDATE topic_watch SET")) {
              topicWatchUpdates++;
            }
            if (sql.contains("name = :tempName")) {
              repositoryRenames++;
            }
            return statement;
          });
      when(statement.param(anyString(), any()))
          .thenAnswer(invocation -> {
            String name = invocation.getArgument(0, String.class);
            Object value = invocation.getArgument(1);
            boundParams.computeIfAbsent(name, ignored -> new ArrayList<>()).add(value);
            Map<String, Object> batchEntry = new LinkedHashMap<>();
            batchEntry.put(name, value);
            currentBatch.add(batchEntry);
            return statement;
          });
      when(statement.update())
          .thenAnswer(invocation -> {
            updateInvocations++;
            currentBatch.clear();
            return 1;
          });
      when(statement.query(Long.class))
          .thenAnswer(invocation -> {
            JdbcClient.MappedQuerySpec<Long> mapped = mock(JdbcClient.MappedQuerySpec.class);
            String sql = lastSql.get();
            if (sql.contains("RETURNING id")) {
              when(mapped.single()).thenReturn(nextId.incrementAndGet());
            }
            if (sql.contains("SELECT id FROM repository WHERE github_id")) {
              if (seedExisting) {
                when(mapped.optional()).thenReturn(Optional.of(2_001L));
              } else {
                when(mapped.optional()).thenReturn(Optional.empty());
              }
            } else if (sql.contains("SELECT id FROM repository")
                && sql.contains("owner_id = :ownerId")) {
              if (seedExisting) {
                when(mapped.optional()).thenReturn(Optional.of(2_002L));
              } else {
                when(mapped.optional()).thenReturn(Optional.empty());
              }
            } else if (sql.contains("SELECT id FROM search_query")) {
              when(mapped.optional())
                  .thenReturn(seedExisting ? Optional.of(5_001L) : Optional.empty());
            } else if (sql.contains("SELECT id FROM topic_watch")) {
              when(mapped.optional())
                  .thenReturn(seedExisting ? Optional.of(6_001L) : Optional.empty());
            } else {
              when(mapped.optional()).thenReturn(Optional.empty());
            }
            return mapped;
          });
    }

    static SeedJdbc forFreshInstall() {
      return new SeedJdbc(false);
    }

    static SeedJdbc forExistingMetadata() {
      return new SeedJdbc(true);
    }

    JdbcClient client() {
      return jdbc;
    }

    long ownerInserts() {
      return ownerInserts;
    }

    long repositoryInserts() {
      return repositoryInserts;
    }

    long repositoryUpdates() {
      return repositoryUpdates;
    }

    long searchQueryUpdates() {
      return searchQueryUpdates;
    }

    long topicWatchUpdates() {
      return topicWatchUpdates;
    }

    long repositoryRenames() {
      return repositoryRenames;
    }

    long updateInvocations() {
      return updateInvocations;
    }

    List<Object> boundParamValues(String name) {
      return boundParams.getOrDefault(name, List.of());
    }
  }
}
