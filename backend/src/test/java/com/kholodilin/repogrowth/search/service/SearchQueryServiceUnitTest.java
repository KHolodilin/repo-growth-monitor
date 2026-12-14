package com.kholodilin.repogrowth.search.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.CollectorSearchSettings;
import com.kholodilin.repogrowth.search.model.SearchQuery;
import com.kholodilin.repogrowth.search.model.SearchRun;
import com.kholodilin.repogrowth.search.model.SearchRunStatus;
import com.kholodilin.repogrowth.search.model.SearchRuntimeSettings;
import com.kholodilin.repogrowth.search.repository.SearchQueryJdbcRepository;
import com.kholodilin.repogrowth.search.repository.SearchResultJdbcRepository;
import com.kholodilin.repogrowth.search.repository.SearchRunJdbcRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SearchQueryServiceUnitTest {
  private final SearchQueryJdbcRepository queries = mock(SearchQueryJdbcRepository.class);
  private final SearchRunJdbcRepository runs = mock(SearchRunJdbcRepository.class);
  private final SearchResultJdbcRepository results = mock(SearchResultJdbcRepository.class);
  private final RepositoryService repositories = mock(RepositoryService.class);
  private SearchQueryService service;
  private final Instant now = Instant.parse("2026-11-22T12:00:00Z");

  @BeforeEach
  void setUp() {
    service =
        new SearchQueryService(
            queries,
            runs,
            results,
            repositories,
            new SearchRuntimeSettings(1, 50, Duration.ofHours(1), 30),
            null);
  }

  @Test
  void createUpdateNormalizeAndChartHelpersCoverDefaults() {
    when(queries.insert(anyLong(), anyString(), anyString(), anyBoolean(), anyInt()))
        .thenAnswer(inv ->
            new SearchQuery(
                1L,
                inv.getArgument(0),
                inv.getArgument(1),
                inv.getArgument(2),
                inv.getArgument(3),
                inv.getArgument(4),
                now,
                now));
    when(queries.findById(1L))
        .thenReturn(Optional.of(new SearchQuery(1L, 9L, "name", "stars:>1", true, 50, now, now)));
    when(queries.findNormalized(anyLong(), anyString(), any())).thenReturn(Optional.empty());
    when(queries.update(anyLong(), anyString(), anyString(), anyBoolean(), anyInt()))
        .thenReturn(new SearchQuery(1L, 9L, "renamed", "stars:>2", false, 40, now, now));
    when(queries.findByRepository(9L))
        .thenReturn(List.of(new SearchQuery(1L, 9L, "name", "stars:>1", true, 50, now, now)));
    when(runs.snapshots(1L)).thenReturn(List.of());
    when(runs.missedDates(1L)).thenReturn(List.of());
    when(runs.latest(1L)).thenReturn(Optional.empty());

    assertThat(service.create(9L, null, "  stars:>1  ", null, null).name()).isEqualTo("stars:>1");
    assertThat(service.update(1L, "renamed", null, null, null).name()).isEqualTo("renamed");
    assertThatThrownBy(() -> SearchQueryService.normalizeQuery(" "))
        .isInstanceOf(ApiException.class);
    assertThat(SearchQueryService.chartSortMode(List.of(), null)).isEqualTo("best_match");
    SearchRun stars =
        new SearchRun(
            2L,
            1L,
            9L,
            LocalDate.of(2026, 11, 22),
            SearchRunStatus.SUCCESS,
            1,
            null,
            null,
            null,
            now,
            now,
            now,
            10,
            1,
            null,
            "stars",
            null,
            null);
    assertThat(SearchQueryService.chartSortMode(List.of(stars), stars, "best_match"))
        .isEqualTo("stars");
    assertThat(service.visibility(9L)).hasSize(1);
    verify(repositories, org.mockito.Mockito.atLeastOnce()).get(9L);
  }

  @Test
  void createHonorsExplicitEnabledAndResultLimit() {
    when(queries.findNormalized(anyLong(), anyString(), any())).thenReturn(Optional.empty());
    when(queries.insert(9L, "custom", "stars:>3", false, 12))
        .thenReturn(new SearchQuery(2L, 9L, "custom", "stars:>3", false, 12, now, now));
    SearchQuery created = service.create(9L, "custom", "stars:>3", false, 12);
    assertThat(created.enabled()).isFalse();
    assertThat(created.resultLimit()).isEqualTo(12);
    verify(queries).insert(9L, "custom", "stars:>3", false, 12);
  }

  @Test
  void createRejectsDuplicateNormalizedQuery() {
    when(queries.findNormalized(9L, "stars:>1", null))
        .thenReturn(Optional.of(new SearchQuery(99L, 9L, "dup", "stars:>1", true, 50, now, now)));
    assertThatThrownBy(() -> service.create(9L, "dup", "stars:>1", true, 50))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("already tracked");
  }

  @Test
  void nullRankSortFallsBackToBestMatchDefaults() {
    SearchQueryService defaults =
        new SearchQueryService(
            queries,
            runs,
            results,
            repositories,
            new SearchRuntimeSettings(1, 50, Duration.ofHours(1), 30),
            null);
    when(queries.findById(3L))
        .thenReturn(Optional.of(new SearchQuery(3L, 9L, "n", "q", true, 50, now, now)));
    when(runs.snapshots(3L)).thenReturn(List.of());
    when(runs.latest(3L)).thenReturn(Optional.empty());
    assertThat(defaults.history(3L).sortMode()).isEqualTo("best_match");
  }

  @Test
  void deleteWithoutCommandsStillRemovesTheQuery() {
    when(queries.findById(1L))
        .thenReturn(Optional.of(new SearchQuery(1L, 9L, "name", "stars:>1", true, 50, now, now)));
    service.delete(1L);
    verify(queries).delete(1L);
  }

  @Test
  void runResultsComputeRankDeltasAgainstThePreviousSnapshot() {
    SearchQuery query = new SearchQuery(4L, 9L, "search", "language:java", true, 50, now, now);
    SearchRun current =
        run(12L, LocalDate.of(2026, 11, 22), 5, "stars", Instant.parse("2026-11-22T08:00:00Z"));
    SearchRun previous =
        run(10L, LocalDate.of(2026, 11, 21), 8, "stars", Instant.parse("2026-11-21T08:00:00Z"));
    when(runs.findById(12L)).thenReturn(Optional.of(current));
    when(queries.findById(4L)).thenReturn(Optional.of(query));
    com.kholodilin.repogrowth.search.model.SearchResult kept =
        result(1L, 12L, 3, 100L);
    com.kholodilin.repogrowth.search.model.SearchResult fresh =
        result(2L, 12L, 7, 200L);
    when(results.findByRun(12L)).thenReturn(List.of(kept, fresh));
    when(runs.previousSnapshot(4L, LocalDate.of(2026, 11, 22), "stars"))
        .thenReturn(Optional.of(previous));
    when(results.findByRun(10L)).thenReturn(List.of(result(9L, 10L, 6, 100L)));

    var payload = service.results(12L);
    assertThat(payload.rows()).hasSize(2);
    assertThat(payload.rows().getFirst().positionDelta()).isEqualTo(3);
    assertThat(payload.rows().get(1).positionDelta()).isNull();
  }

  @Test
  void historyBuildsChangeBestAndMissedDatesForComparableRuns() {
    SearchQuery query = new SearchQuery(4L, 9L, "search", "language:java", true, 50, now, now);
    when(queries.findById(4L)).thenReturn(Optional.of(query));
    SearchRun monthBaseline =
        run(9L, LocalDate.of(2026, 10, 15), 20, "stars", Instant.parse("2026-10-15T08:00:00Z"));
    SearchRun baseline =
        run(10L, LocalDate.of(2026, 11, 10), 12, "stars", Instant.parse("2026-11-10T08:00:00Z"));
    SearchRun latest =
        run(12L, LocalDate.of(2026, 11, 22), 5, "stars", Instant.parse("2026-11-22T08:00:00Z"));
    when(runs.snapshots(4L)).thenReturn(List.of(monthBaseline, baseline, latest));
    when(runs.latest(4L)).thenReturn(Optional.of(latest));
    when(runs.missedDates(4L))
        .thenReturn(List.of(LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 20)));

    SearchQueryService starsPreferred =
        new SearchQueryService(
            queries,
            runs,
            results,
            repositories,
            new SearchRuntimeSettings(1, 50, Duration.ofHours(1), 30),
            new CollectorSearchSettings("stars", "desc"));
    var history = starsPreferred.history(4L);

    assertThat(history.currentRank()).isEqualTo(5);
    assertThat(history.bestRank()).isEqualTo(5);
    assertThat(history.change7d()).isEqualTo(7);
    assertThat(history.change30d()).isEqualTo(15);
    assertThat(history.sortMode()).isEqualTo("stars");
    assertThat(history.missedDates())
        .containsExactly(LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 20));
    assertThat(history.points()).hasSize(3);
    assertThat(history.lastChecked()).isEqualTo(Instant.parse("2026-11-22T08:00:00Z"));
  }

  private static SearchRun run(
      long id, LocalDate date, Integer position, String sortMode, Instant snapshotAt) {
    return new SearchRun(
        id,
        4L,
        9L,
        date,
        SearchRunStatus.SUCCESS,
        1,
        null,
        null,
        null,
        snapshotAt,
        snapshotAt,
        snapshotAt,
        10,
        position,
        null,
        sortMode,
        null,
        null);
  }

  private static com.kholodilin.repogrowth.search.model.SearchResult result(
      long id, long runId, int position, long githubId) {
    return new com.kholodilin.repogrowth.search.model.SearchResult(
        id,
        runId,
        position,
        githubId,
        "acme/demo",
        "acme",
        1,
        1,
        1,
        1,
        "Java",
        "desc",
        "https://github.com/acme/demo",
        nowStatic(),
        nowStatic(),
        nowStatic(),
        com.kholodilin.repogrowth.catalog.model.ActivityStatus.ACTIVE,
        nowStatic());
  }

  private static Instant nowStatic() {
    return Instant.parse("2026-11-22T12:00:00Z");
  }
}
