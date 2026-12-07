package com.kholodilin.repogrowth.stats.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.stats.model.RepositoryDailyStats;
import java.sql.Array;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

@SuppressWarnings("unchecked")
class StatsJdbcRepositoryTest {
  JdbcClient jdbc;
  JdbcClient.StatementSpec statement;
  StatsJdbcRepository repo;
  LocalDate date = LocalDate.parse("2026-06-01");

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcClient.class);
    statement = mock(JdbcClient.StatementSpec.class);
    repo = new StatsJdbcRepository(jdbc);
    when(jdbc.sql(anyString())).thenReturn(statement);
    when(statement.param(anyString(), any())).thenReturn(statement);
    when(statement.update()).thenReturn(1);
  }

  @Test
  void statsQueriesAndReadLogins() throws Exception {
    var daily = new RepositoryDailyStats(date, 1, 2, 3, 4);
    JdbcClient.MappedQuerySpec<RepositoryDailyStats> mapped =
        mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<RepositoryDailyStats>>any()))
        .thenReturn(mapped);
    when(mapped.list()).thenReturn(List.of(daily));
    when(mapped.optional()).thenReturn(Optional.of(daily));
    assertThat(repo.dailyStatsHistory(1, null)).containsExactly(daily);
    assertThat(repo.latestDailyStats(1)).contains(daily);
    repo.upsertDailyStats(1, date, 1, 2, 3, 4, 5);
    repo.replaceContributorLogins(1, date, List.of("a"));
    assertThat(repo.dailyStats(Set.of(), date, date)).isEmpty();
    JdbcClient.MappedQuerySpec<Long> sum = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Long.class)).thenReturn(sum);
    when(sum.optional()).thenReturn(Optional.of(5L));
    assertThat(repo.starsChangeSince(date)).isEqualTo(5L);
    Array arr = mock(Array.class);
    when(arr.getArray()).thenReturn(new Object[] {"u"});
    assertThat(StatsJdbcRepository.readLogins(true, arr)).containsExactly("u");
    assertThat(StatsJdbcRepository.readLogins(false, null)).isNull();
  }
}
