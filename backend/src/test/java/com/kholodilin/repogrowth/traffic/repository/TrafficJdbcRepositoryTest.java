package com.kholodilin.repogrowth.traffic.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.traffic.model.DailyTotals;
import com.kholodilin.repogrowth.traffic.model.LatestTrafficDate;
import com.kholodilin.repogrowth.traffic.model.PathSnapshot;
import com.kholodilin.repogrowth.traffic.model.ReferrerSnapshot;
import com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals;
import com.kholodilin.repogrowth.traffic.model.RepositoryPeriodTotals;
import com.kholodilin.repogrowth.traffic.model.SnapshotObservation;
import com.kholodilin.repogrowth.traffic.model.StoredTrafficDay;
import com.kholodilin.repogrowth.traffic.model.TrafficDaily;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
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
class TrafficJdbcRepositoryTest {

  private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
  private static final LocalDate TO = LocalDate.of(2026, 11, 7);

  JdbcClient jdbc;
  JdbcClient.StatementSpec statement;
  TrafficJdbcRepository repo;
  AtomicReference<String> lastSql;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcClient.class);
    statement = mock(JdbcClient.StatementSpec.class);
    lastSql = new AtomicReference<>("");
    repo = new TrafficJdbcRepository(jdbc);
    when(jdbc.sql(anyString()))
        .thenAnswer(invocation -> {
          lastSql.set(invocation.getArgument(0, String.class));
          return statement;
        });
    when(statement.param(anyString(), any())).thenReturn(statement);
  }

  @Test
  void observedDaysGuardsEmptyIdsAndInvertedRange() {
    assertThat(repo.observedDays(Set.of(), FROM, TO)).isZero();
    assertThat(repo.observedDays(Set.of(1L), TO, FROM)).isZero();
    verify(jdbc, never()).sql(anyString());

    JdbcClient.MappedQuerySpec<Long> longQuery = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Long.class)).thenReturn(longQuery);
    when(longQuery.single()).thenReturn(42L);
    assertThat(repo.observedDays(Set.of(1L, 2L), FROM, TO)).isEqualTo(42L);
  }

  @Test
  void batchObservedDaysGuardsEmptyInputAndGroupsByRepository() throws Exception {
    assertThat(repo.observedDaysByRepository(Set.of(), FROM, TO)).isEmpty();
    assertThat(repo.observedDaysByRepository(Set.of(1L), TO, FROM)).isEmpty();
    verify(jdbc, never()).sql(anyString());

    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("repository_id")).thenReturn(7L);
    when(rs.getLong("observed_days")).thenReturn(5L);
    JdbcClient.MappedQuerySpec<Object> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<Object>>any()))
        .thenAnswer(invocation -> {
          Object row = invocation.getArgument(0, RowMapper.class).mapRow(rs, 0);
          when(mapped.list()).thenReturn(List.of(row));
          return mapped;
        });

    assertThat(repo.observedDaysByRepository(Set.of(7L, 8L), FROM, TO))
        .containsExactly(java.util.Map.entry(7L, 5L));
    assertThat(lastSql.get()).contains("GROUP BY repository_id");
  }

  @Test
  void batchTotalsGuardsEmptyIdsAndAppliesOnlyPresentBounds() throws Exception {
    assertThat(repo.totalsByRepository(Set.of(), FROM, TO)).isEmpty();
    verify(jdbc, never()).sql(anyString());

    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("repository_id")).thenReturn(7L);
    when(rs.getLong("views")).thenReturn(10L);
    when(rs.getLong("unique_visitors")).thenReturn(4L);
    when(rs.getLong("clones")).thenReturn(2L);
    when(rs.getLong("unique_cloners")).thenReturn(1L);
    JdbcClient.MappedQuerySpec<Object> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<Object>>any()))
        .thenAnswer(invocation -> {
          Object row = invocation.getArgument(0, RowMapper.class).mapRow(rs, 0);
          when(mapped.list()).thenReturn(List.of(row));
          return mapped;
        });

    assertThat(repo.totalsByRepository(Set.of(7L), FROM, TO))
        .containsExactly(java.util.Map.entry(7L, new TrafficTotals(10, 4, 2, 1)));
    assertThat(lastSql.get()).contains(":fromDate").contains(":toDate");

    repo.totalsByRepository(Set.of(7L), null, null);
    assertThat(lastSql.get())
        .doesNotContain(":fromDate")
        .doesNotContain(":toDate")
        .contains("GROUP BY repository_id");

    repo.totalsByRepository(Set.of(7L), FROM, null);
    assertThat(lastSql.get()).contains(":fromDate").doesNotContain(":toDate");
  }

  @Test
  void upsertMutationsInvokeUpdate() {
    when(statement.update()).thenReturn(1);
    repo.upsertDaily(9L, FROM, 10, 5, 2, 1);
    repo.upsertDailyPartial(9L, FROM, 10L, null, 2L, 1L);
    repo.deleteReferrerSnapshot(9L, FROM);
    repo.deletePathSnapshot(9L, FROM);
    repo.insertReferrers(9L, FROM, Instant.parse("2026-11-01T10:00:00Z"), "github.com", 3, 2);
    repo.insertPath(
        9L, FROM, Instant.parse("2026-11-01T10:00:00Z"), "/readme", "README", 4, 3, true);
    verify(statement, org.mockito.Mockito.atLeast(6)).update();
  }

  @Test
  void historyBranchesOnFromInclusive() {
    TrafficDaily row = new TrafficDaily(1L, 9L, FROM, 10, 5, 2, 1);
    JdbcClient.MappedQuerySpec<TrafficDaily> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(mapped.list()).thenReturn(List.of(row));
    when(statement.query(ArgumentMatchers.<RowMapper<TrafficDaily>>any())).thenReturn(mapped);

    assertThat(repo.history(9L, null)).containsExactly(row);
    assertThat(lastSql.get()).doesNotContain("traffic_date >=");
    assertThat(repo.history(9L, FROM)).containsExactly(row);
    assertThat(lastSql.get()).contains("traffic_date >=");

    assertThat(repo.historyForRepositories(null, FROM)).isEmpty();
    assertThat(repo.historyForRepositories(List.of(), FROM)).isEmpty();
    assertThat(repo.historyForRepositories(List.of(9L), null)).containsExactly(row);
    assertThat(lastSql.get()).doesNotContain("traffic_date >=");
    assertThat(repo.historyForRepositories(List.of(9L, 10L), FROM)).containsExactly(row);
    assertThat(lastSql.get()).contains("traffic_date >=").contains("IN (:repositoryIds)");
  }

  @Test
  void totalsAndPortfolioAggregateQueries() {
    TrafficTotals totals = new TrafficTotals(100, 50, 20, 10);
    JdbcClient.MappedQuerySpec<TrafficTotals> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(mapped.single()).thenReturn(totals);
    when(statement.query(ArgumentMatchers.<RowMapper<TrafficTotals>>any()))
        .thenAnswer(
            invocation -> {
              ResultSet rs = mock(ResultSet.class);
              when(rs.getLong("views")).thenReturn(100L);
              when(rs.getLong("unique_visitors")).thenReturn(50L);
              when(rs.getLong("clones")).thenReturn(20L);
              when(rs.getLong("unique_cloners")).thenReturn(10L);
              invocation.getArgument(0, RowMapper.class).mapRow(rs, 0);
              return mapped;
            });

    assertThat(repo.totals(9L, null)).isEqualTo(totals);
    assertThat(repo.totals(9L, FROM)).isEqualTo(totals);
    assertThat(repo.totalsInRange(9L, FROM, TO)).isEqualTo(totals);
    assertThat(repo.portfolioTotals(null)).isEqualTo(totals);
    assertThat(repo.portfolioTotals(FROM)).isEqualTo(totals);
    assertThat(repo.portfolioTotalsInRange(FROM, TO)).isEqualTo(totals);
  }

  @Test
  void optionalDatesFilterNulls() {
    JdbcClient.MappedQuerySpec<LocalDate> dateQuery = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(LocalDate.class)).thenReturn(dateQuery);
    when(dateQuery.optional()).thenReturn(Optional.of(FROM), Optional.empty(), Optional.of(TO));

    assertThat(repo.latestDate(9L)).contains(FROM);
    assertThat(repo.latestDate(9L)).isEmpty();
    assertThat(repo.earliestReferrerSnapshotDate(9L)).contains(TO);
    assertThat(repo.earliestPathSnapshotDate(9L, false)).contains(TO);
    assertThat(repo.earliestTrackedTrafficDate()).contains(TO);
  }

  @Test
  void trackedListsAndFlags() {
    StoredTrafficDay stored = new StoredTrafficDay(9L, FROM);
    LatestTrafficDate latest = new LatestTrafficDate(9L, TO);
    JdbcClient.MappedQuerySpec<?> listMapped = mock(JdbcClient.MappedQuerySpec.class);
    when(listMapped.list())
        .thenAnswer(invocation -> {
          if (lastSql.get().contains("MAX(t.traffic_date)")) {
            return List.of(latest);
          }
          return List.of(stored);
        });
    when(statement.query(ArgumentMatchers.<RowMapper<?>>any()))
        .thenAnswer(invocation -> listMapped);

    assertThat(repo.trackedTrafficDays(FROM, TO)).containsExactly(stored);
    assertThat(repo.latestTrackedTrafficDates()).containsExactly(latest);

    JdbcClient.MappedQuerySpec<Boolean> boolQuery = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Boolean.class)).thenReturn(boolQuery);
    when(boolQuery.single()).thenReturn(true);
    assertThat(repo.hasTrackedTraffic()).isTrue();
  }

  @Test
  void latestSavedTrafficAtReturnsNullWhenMissing() {
    JdbcClient.MappedQuerySpec<Instant> instantQuery = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Instant.class)).thenReturn(instantQuery);
    when(instantQuery.optional()).thenReturn(Optional.empty());
    assertThat(repo.latestSavedTrafficAt(Set.of(1L, 2L))).isNull();
    Instant at = Instant.parse("2026-11-01T12:00:00Z");
    when(instantQuery.optional()).thenReturn(Optional.of(at));
    assertThat(repo.latestSavedTrafficAt(Set.of(1L))).isEqualTo(at);
  }

  @Test
  void portfolioBreakdownRowMappers() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getObject("traffic_date", LocalDate.class)).thenReturn(FROM);
    when(rs.getLong("id")).thenReturn(9L);
    when(rs.getString("full_name")).thenReturn("acme/demo");
    when(rs.getLong("unique_visitors")).thenReturn(7L);
    when(rs.getLong("views")).thenReturn(14L);
    when(rs.getLong("clones")).thenReturn(3L);
    when(rs.getLong("unique_cloners")).thenReturn(2L);
    when(rs.getInt("stars")).thenReturn(5);
    when(rs.getInt("forks")).thenReturn(2);
    when(rs.getBoolean("archived")).thenReturn(false);
    when(rs.getTimestamp("last_commit_at")).thenReturn(null);
    when(rs.getTimestamp("github_pushed_at"))
        .thenReturn(Timestamp.from(Instant.parse("2026-11-01T08:00:00Z")));

    AtomicReference<RepositoryPeriodTotals> periodTotals = new AtomicReference<>();
    AtomicReference<DailyTotals> dailyTotals = new AtomicReference<>();
    AtomicReference<RepositoryDayTotals> repoDayTotals = new AtomicReference<>();

    JdbcClient.MappedQuerySpec<RepositoryPeriodTotals> periodMapped =
        mock(JdbcClient.MappedQuerySpec.class);
    JdbcClient.MappedQuerySpec<DailyTotals> dailyMapped = mock(JdbcClient.MappedQuerySpec.class);
    JdbcClient.MappedQuerySpec<RepositoryDayTotals> repoDayMapped =
        mock(JdbcClient.MappedQuerySpec.class);
    when(periodMapped.list()).thenAnswer(inv -> List.of(periodTotals.get()));
    when(dailyMapped.list()).thenAnswer(inv -> List.of(dailyTotals.get()));
    when(repoDayMapped.list()).thenAnswer(inv -> List.of(repoDayTotals.get()));

    when(statement.query(ArgumentMatchers.<RowMapper<?>>any()))
        .thenAnswer(invocation -> {
          RowMapper<?> mapper = invocation.getArgument(0, RowMapper.class);
          if (lastSql.get().contains("GROUP BY r.id")) {
            periodTotals.set((RepositoryPeriodTotals) mapper.mapRow(rs, 0));
            return periodMapped;
          }
          if (lastSql.get().contains("GROUP BY t.traffic_date")) {
            dailyTotals.set((DailyTotals) mapper.mapRow(rs, 0));
            return dailyMapped;
          }
          repoDayTotals.set((RepositoryDayTotals) mapper.mapRow(rs, 0));
          return repoDayMapped;
        });

    assertThat(repo.totalsByTrackedRepository(FROM, TO))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.fullName()).isEqualTo("acme/demo");
          assertThat(row.lastCommitAt()).isNull();
          assertThat(row.githubPushedAt()).isEqualTo(Instant.parse("2026-11-01T08:00:00Z"));
        });
    assertThat(repo.dailyPortfolio(FROM, TO))
        .singleElement()
        .extracting(DailyTotals::views)
        .isEqualTo(14L);
    assertThat(repo.dailyByRepository(FROM, TO))
        .singleElement()
        .extracting(RepositoryDayTotals::uniqueCloners)
        .isEqualTo(2L);
  }

  @Test
  void snapshotDeltaQueriesMergeEmptyHeaders() throws Exception {
    SnapshotObservation observation = new SnapshotObservation(FROM, "github.com", null, 5, 3);
    JdbcClient.MappedQuerySpec<SnapshotObservation> obsMapped =
        mock(JdbcClient.MappedQuerySpec.class);
    when(obsMapped.list()).thenReturn(List.of(observation));

    JdbcClient.MappedQuerySpec<LocalDate> headerDates = mock(JdbcClient.MappedQuerySpec.class);
    when(headerDates.list()).thenReturn(List.of(TO));

    when(statement.query(ArgumentMatchers.<RowMapper<SnapshotObservation>>any()))
        .thenReturn(obsMapped);
    when(statement.query(LocalDate.class)).thenReturn(headerDates);

    List<SnapshotObservation> referrers = repo.referrerSnapshotsForDelta(9L, FROM, TO);
    assertThat(referrers).hasSize(2);
    assertThat(referrers)
        .extracting(SnapshotObservation::snapshotDate)
        .containsExactlyInAnyOrder(FROM, TO);

    List<SnapshotObservation> paths = repo.pathSnapshotsForDelta(9L, FROM, TO, false);
    assertThat(paths).hasSize(2);
  }

  @Test
  void latestReferrerSnapshotMapsRows() throws Exception {
    ResultSet referrerRs = mock(ResultSet.class);
    when(referrerRs.getTimestamp("snapshot_at"))
        .thenReturn(Timestamp.from(Instant.parse("2026-11-01T09:00:00Z")));
    when(referrerRs.getString("referrer")).thenReturn("github.com");
    when(referrerRs.getInt("views")).thenReturn(10);
    when(referrerRs.getInt("unique_visitors")).thenReturn(4);

    java.util.ArrayList<Object> capturedReferrers = new java.util.ArrayList<>();
    JdbcClient.MappedQuerySpec<?> referrerMapped = mock(JdbcClient.MappedQuerySpec.class);
    when(referrerMapped.list()).thenAnswer(invocation -> capturedReferrers);
    when(statement.query(ArgumentMatchers.<RowMapper<?>>any()))
        .thenAnswer(invocation -> {
          RowMapper<?> mapper = invocation.getArgument(0, RowMapper.class);
          capturedReferrers.add(mapper.mapRow(referrerRs, 0));
          return referrerMapped;
        });

    ReferrerSnapshot populated = repo.latestReferrerSnapshot(9L);
    assertThat(populated.snapshotAt()).isEqualTo(Instant.parse("2026-11-01T09:00:00Z"));
    assertThat(populated.rows())
        .singleElement()
        .satisfies(row -> {
          assertThat(row.referrer()).isEqualTo("github.com");
          assertThat(row.views()).isEqualTo(10);
        });
  }

  @Test
  void latestPathSnapshotMapsRows() throws Exception {
    ResultSet pathRs = mock(ResultSet.class);
    when(pathRs.getTimestamp("snapshot_at"))
        .thenReturn(Timestamp.from(Instant.parse("2026-11-01T09:30:00Z")));
    when(pathRs.getString("path")).thenReturn("/readme");
    when(pathRs.getString("title")).thenReturn("README");
    when(pathRs.getInt("views")).thenReturn(12);
    when(pathRs.getInt("unique_visitors")).thenReturn(6);
    when(pathRs.getBoolean("service_path")).thenReturn(false);

    java.util.ArrayList<Object> capturedPaths = new java.util.ArrayList<>();
    JdbcClient.MappedQuerySpec<?> pathMapped = mock(JdbcClient.MappedQuerySpec.class);
    when(pathMapped.list()).thenAnswer(invocation -> capturedPaths);
    when(statement.query(ArgumentMatchers.<RowMapper<?>>any()))
        .thenAnswer(invocation -> {
          RowMapper<?> mapper = invocation.getArgument(0, RowMapper.class);
          capturedPaths.add(mapper.mapRow(pathRs, 0));
          return pathMapped;
        });

    PathSnapshot paths = repo.latestPathSnapshot(9L, true);
    assertThat(paths.snapshotAt()).isEqualTo(Instant.parse("2026-11-01T09:30:00Z"));
    assertThat(paths.rows())
        .singleElement()
        .satisfies(row -> assertThat(row.path()).isEqualTo("/readme"));
  }

  @Test
  void latestReferrerSnapshotFallsBackToHeaderWhenNoRows() throws Exception {
    java.util.ArrayList<Object> capturedReferrers = new java.util.ArrayList<>();
    JdbcClient.MappedQuerySpec<Object> referrerMapped = mock(JdbcClient.MappedQuerySpec.class);
    when(referrerMapped.list()).thenAnswer(invocation -> capturedReferrers);
    when(statement.query(ArgumentMatchers.<RowMapper<?>>any()))
        .thenAnswer(invocation -> {
          RowMapper<?> mapper = invocation.getArgument(0, RowMapper.class);
          if (lastSql.get().contains("traffic_referrer_snapshot s")) {
            return referrerMapped;
          }
          ResultSet headerRs = mock(ResultSet.class);
          when(headerRs.getTimestamp(1))
              .thenReturn(Timestamp.from(Instant.parse("2026-11-01T08:00:00Z")));
          JdbcClient.MappedQuerySpec<Instant> headerMapped = mock(JdbcClient.MappedQuerySpec.class);
          when(headerMapped.optional())
              .thenReturn(Optional.of(Instant.parse("2026-11-01T08:00:00Z")));
          mapper.mapRow(headerRs, 0);
          return headerMapped;
        });

    ReferrerSnapshot empty = repo.latestReferrerSnapshot(9L);
    assertThat(empty.snapshotAt()).isEqualTo(Instant.parse("2026-11-01T08:00:00Z"));
    assertThat(empty.rows()).isEmpty();
  }
}
