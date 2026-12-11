package com.kholodilin.repogrowth.stats.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.stats.model.RepositoryDailyStats;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import java.sql.Array;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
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
  AtomicReference<String> lastSql = new AtomicReference<>("");
  List<String> sqlCalls = new ArrayList<>();
  LocalDate date = LocalDate.parse("2026-06-01");
  RepositoryDailyStats daily = new RepositoryDailyStats(date, 11, 22, 33, 44);

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcClient.class);
    statement = mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
    repo = new StatsJdbcRepository(jdbc);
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
  void dailyStatsHistoryNullFromOmitsLowerBound() {
    stubDailyMapped(List.of(daily), Optional.of(daily));
    assertThat(repo.dailyStatsHistory(1, null)).containsExactly(daily);
    assertThat(lastSql.get()).contains("repository_id = :repositoryId").doesNotContain(":fromDate");
    verify(statement).param("repositoryId", 1L);
  }

  @Test
  void dailyStatsHistoryFromInclusiveBindsDateBound() {
    stubDailyMapped(List.of(daily), Optional.of(daily));
    assertThat(repo.dailyStatsHistory(1, date)).containsExactly(daily);
    assertThat(lastSql.get()).contains("stat_date >= :fromDate");
    verify(statement).param("fromDate", date);
  }

  @Test
  void latestDailyStatsWithoutAsOfUsesAbsoluteLatest() {
    stubDailyMapped(List.of(daily), Optional.of(daily));
    assertThat(repo.latestDailyStats(1)).contains(daily);
    assertThat(lastSql.get()).contains("ORDER BY stat_date DESC").doesNotContain(":asOf");
  }

  @Test
  void latestDailyStatsOnOrBeforeBindsAsOf() {
    stubDailyMapped(List.of(daily), Optional.of(daily));
    assertThat(repo.latestDailyStatsOnOrBefore(1, date)).contains(daily);
    assertThat(lastSql.get()).contains("stat_date <= :asOf");
    verify(statement).param("asOf", date);
  }

  @Test
  void latestTrackedDailyStatsOnOrBeforeBindsNullOrDate() {
    RepositoryStatDay tip =
        new RepositoryStatDay(1L, "acme/outbox", date, 11, 33, 22, 44, List.of("a"));
    JdbcClient.MappedQuerySpec<RepositoryStatDay> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<RepositoryStatDay>>any())).thenReturn(mapped);
    when(mapped.list()).thenReturn(List.of(tip));

    assertThat(repo.latestTrackedDailyStatsOnOrBefore(null)).containsExactly(tip);
    assertThat(lastSql.get()).contains(":asOf::date IS NULL OR s.stat_date <= :asOf");
    verify(statement).param("asOf", (Object) null);

    assertThat(repo.latestTrackedDailyStatsOnOrBefore(date)).containsExactly(tip);
    verify(statement).param("asOf", date);
    assertThat(tip.stars()).isEqualTo(11);
    assertThat(tip.forks()).isEqualTo(33);
    assertThat(tip.watchers()).isEqualTo(22);
    assertThat(tip.contributors()).isEqualTo(44);
    assertThat(tip.contributorLogins()).containsExactly("a");
  }

  @Test
  void latestDailyStatsOnOrBeforeForIdsShortCircuitsEmptyAndMapsFields() {
    assertThat(repo.latestDailyStatsOnOrBefore(Set.of(), date)).isEmpty();

    RepositoryStatDay tip = new RepositoryStatDay(9L, "acme/x", date, 1, 2, 3, 4, null);
    JdbcClient.MappedQuerySpec<RepositoryStatDay> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<RepositoryStatDay>>any())).thenReturn(mapped);
    when(mapped.list()).thenReturn(List.of(tip));

    assertThat(repo.latestDailyStatsOnOrBefore(Set.of(9L), date)).containsExactly(tip);
    assertThat(lastSql.get()).contains("s.repository_id IN (:repositoryIds)");
    verify(statement).param("repositoryIds", Set.of(9L));
    verify(statement).param("asOf", date);
    assertThat(tip.stars()).isEqualTo(1);
    assertThat(tip.forks()).isEqualTo(2);
    assertThat(tip.watchers()).isEqualTo(3);
    assertThat(tip.contributors()).isEqualTo(4);
  }

  @Test
  void trackedDailyStatsBindsFromAndTo() {
    RepositoryStatDay day =
        new RepositoryStatDay(1L, "acme/outbox", date, 11, 33, 22, 44, List.of());
    JdbcClient.MappedQuerySpec<RepositoryStatDay> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<RepositoryStatDay>>any())).thenReturn(mapped);
    when(mapped.list()).thenReturn(List.of(day));

    LocalDate to = date.plusDays(2);
    assertThat(repo.trackedDailyStats(date, to)).containsExactly(day);
    verify(statement).param("fromDate", date);
    verify(statement).param("toDate", to);
  }

  @Test
  void upsertAndContributorLoginsAndStarsChange() throws Exception {
    stubDailyMapped(List.of(daily), Optional.of(daily));
    repo.upsertDailyStats(1, date, 1, 2, 3, 4, 5);
    assertThat(lastSql.get()).contains("INSERT INTO repository_daily_stats");
    verify(statement).param("stars", 1);
    verify(statement).param("watchers", 2);
    verify(statement).param("forks", 3);
    verify(statement).param("contributors", 5);

    repo.replaceContributorLogins(1, date, List.of("a"));
    assertThat(sqlCalls.stream().anyMatch(s -> s.contains("contributor_logins_collected")))
        .isTrue();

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

  private void stubDailyMapped(
      List<RepositoryDailyStats> list, Optional<RepositoryDailyStats> optional) {
    JdbcClient.MappedQuerySpec<RepositoryDailyStats> mapped =
        mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<RepositoryDailyStats>>any()))
        .thenReturn(mapped);
    when(mapped.list()).thenReturn(list);
    when(mapped.optional()).thenReturn(optional);
  }
}
