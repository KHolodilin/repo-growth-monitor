package com.kholodilin.repogrowth.topics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.RankChangeMath;
import com.kholodilin.repogrowth.topics.model.TopicResult;
import com.kholodilin.repogrowth.topics.model.TopicRun;
import com.kholodilin.repogrowth.topics.model.TopicRunStatus;
import com.kholodilin.repogrowth.topics.model.TopicWatch;
import com.kholodilin.repogrowth.topics.repository.TopicResultJdbcRepository;
import com.kholodilin.repogrowth.topics.repository.TopicRunJdbcRepository;
import com.kholodilin.repogrowth.topics.repository.TopicWatchJdbcRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TopicVisibilityServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-10T12:00:00Z");
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 10);

  @Mock TopicWatchJdbcRepository watchRepository;
  @Mock TopicRunJdbcRepository runRepository;
  @Mock TopicResultJdbcRepository resultRepository;
  @Mock TopicWatchSync topicWatchSync;
  @Mock RepositoryService repositoryService;

  TopicVisibilityService service;

  @BeforeEach
  void setUp() {
    service =
        new TopicVisibilityService(
            watchRepository, runRepository, resultRepository, topicWatchSync, repositoryService);
  }

  @Test
  void parseAllLanguagesAcceptsAliasesAndRejectsUnknownScope() {
    assertThat(TopicVisibilityService.parseAllLanguages(null)).isTrue();
    assertThat(TopicVisibilityService.parseAllLanguages("  ")).isTrue();
    assertThat(TopicVisibilityService.parseAllLanguages("ALL")).isTrue();
    assertThat(TopicVisibilityService.parseAllLanguages("language")).isFalse();
    assertThatThrownBy(() -> TopicVisibilityService.parseAllLanguages("repo"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("all or language");
  }

  @Test
  void historyBuildsRankMovementChangeWindowsAndMissedDates() {
    TopicWatch watch = watch(11L, "kafka", null);
    when(watchRepository.findById(11L)).thenReturn(Optional.of(watch));
    TopicRun oldest = run(101L, watch.id(), TODAY.minusDays(30), 12, 70);
    TopicRun weekBaseline = run(102L, watch.id(), TODAY.minusDays(7), 8, 75);
    TopicRun latest = run(103L, watch.id(), TODAY, 5, 80);
    when(runRepository.snapshots(11L)).thenReturn(List.of(oldest, weekBaseline, latest));
    when(runRepository.latest(11L)).thenReturn(Optional.of(latest));
    when(runRepository.missedDates(11L)).thenReturn(List.of(TODAY.minusDays(2)));

    TopicVisibilityService.TopicHistory history = service.history(11L);

    assertThat(history.currentRank()).isEqualTo(5);
    assertThat(history.change().kind()).isEqualTo(RankChangeMath.Kind.IMPROVED);
    assertThat(history.change().amount()).isEqualTo(3);
    assertThat(history.change7d()).isEqualTo(3);
    assertThat(history.change30d()).isEqualTo(7);
    assertThat(history.bestRank()).isEqualTo(5);
    assertThat(history.points()).hasSize(3);
    assertThat(history.totalResults()).isEqualTo(80);
    assertThat(history.searchStatus()).isEqualTo(TopicRunStatus.SUCCESS.name());
    assertThat(history.missedDates()).containsExactly(TODAY.minusDays(2));
  }

  @Test
  void historyHandlesEmptyRunsAndExitedRank() {
    TopicWatch watch = watch(12L, "spring-boot", "Java");
    when(watchRepository.findById(12L)).thenReturn(Optional.of(watch));
    TopicRun previous = run(201L, watch.id(), TODAY.minusDays(1), 4, 80);
    TopicRun latest = run(202L, watch.id(), TODAY, null, 80);
    when(runRepository.snapshots(12L)).thenReturn(List.of(previous, latest));
    when(runRepository.latest(12L)).thenReturn(Optional.of(latest));
    when(runRepository.missedDates(12L)).thenReturn(List.of());

    TopicVisibilityService.TopicHistory history = service.history(12L);

    assertThat(history.currentRank()).isNull();
    assertThat(history.change().kind()).isEqualTo(RankChangeMath.Kind.EXITED);
    assertThat(history.bestRank()).isEqualTo(4);
    assertThat(history.change7d()).isNull();
    assertThat(history.lastChecked()).isEqualTo(latest.snapshotAt());
  }

  @Test
  void visibilityAndHistoryByTopicResolveWatchesForScope() {
    Repository repo = repository(301L);
    TopicWatch allWatch = watch(21L, "kafka", null);
    TopicWatch languageWatch = watch(22L, "kafka", "Java");
    when(repositoryService.get(301L)).thenReturn(repo);
    when(watchRepository.findEnabledByRepository(301L, true)).thenReturn(List.of(allWatch));
    when(watchRepository.findEnabledByRepository(301L, false)).thenReturn(List.of(languageWatch));
    when(watchRepository.findById(21L)).thenReturn(Optional.of(allWatch));
    when(watchRepository.findById(22L)).thenReturn(Optional.of(languageWatch));
    when(runRepository.snapshots(21L)).thenReturn(List.of());
    when(runRepository.snapshots(22L)).thenReturn(List.of());
    when(runRepository.latest(21L)).thenReturn(Optional.empty());
    when(runRepository.latest(22L)).thenReturn(Optional.empty());
    when(runRepository.missedDates(21L)).thenReturn(List.of());
    when(runRepository.missedDates(22L)).thenReturn(List.of());

    assertThat(service.visibility(301L, "all"))
        .singleElement()
        .extracting(h -> h.watch().id())
        .isEqualTo(21L);
    assertThat(service.visibility(301L, "language"))
        .singleElement()
        .extracting(h -> h.watch().language())
        .isEqualTo("Java");

    TopicVisibilityService.TopicHistory byTopic = service.historyByTopic(301L, "KAFKA", "all");
    assertThat(byTopic.watch().topic()).isEqualTo("kafka");
    verify(repositoryService, org.mockito.Mockito.times(3)).get(301L);
    verify(watchRepository, org.mockito.Mockito.times(2)).findEnabledByRepository(301L, true);

    assertThatThrownBy(() -> service.historyByTopic(301L, "missing", "all"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Topic watch not found");
  }

  @Test
  void runNowAndRunAllRequireCollectorOrchestration() {
    assertThatThrownBy(() -> service.runNow(1L))
        .isInstanceOf(ApiException.class)
        .hasMessage("Collector orchestration is required");
    assertThatThrownBy(() -> service.runAll(301L, "all"))
        .isInstanceOf(ApiException.class)
        .hasMessage("Collector orchestration is required");
  }

  @Test
  void resultsAndLatestResultsExposePositionDeltas() {
    TopicWatch watch = watch(31L, "observability", null);
    TopicRun previousRun = run(401L, watch.id(), TODAY.minusDays(1), 3, 80);
    TopicRun currentRun = run(402L, watch.id(), TODAY, 2, 82);
    when(watchRepository.findById(31L)).thenReturn(Optional.of(watch));
    when(runRepository.findById(402L)).thenReturn(Optional.of(currentRun));
    when(runRepository.previousSnapshot(watch.id(), TODAY)).thenReturn(Optional.of(previousRun));
    when(resultRepository.findByRun(402L))
        .thenReturn(List.of(result(402L, 301L, 2), result(402L, 999L, 1)));
    when(resultRepository.findByRun(401L))
        .thenReturn(List.of(result(401L, 301L, 4), result(401L, 999L, 1)));
    when(runRepository.latestSnapshot(31L)).thenReturn(Optional.of(currentRun));

    TopicVisibilityService.TopicRunResults results = service.results(402L);
    assertThat(results.rows()).hasSize(2);
    assertThat(
            results.rows().stream()
                .filter(row -> row.result().githubRepositoryId() == 301L)
                .findFirst()
                .orElseThrow()
                .positionDelta())
        .isEqualTo(2);

    TopicVisibilityService.TopicRunResults latest = service.latestResults(31L);
    assertThat(latest.run().id()).isEqualTo(402L);

    when(runRepository.latestSnapshot(31L)).thenReturn(Optional.empty());
    when(runRepository.latest(31L)).thenReturn(Optional.of(currentRun));
    assertThat(service.latestResults(31L).run().id()).isEqualTo(402L);

    when(runRepository.latestSnapshot(31L)).thenReturn(Optional.empty());
    when(runRepository.latest(31L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.latestResults(31L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Topic results not found");
  }

  @Test
  void getWatchThrowsWhenMissing() {
    when(watchRepository.findById(99L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.getWatch(99L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Topic watch not found");
  }

  private static TopicWatch watch(long id, String topic, String language) {
    return new TopicWatch(id, 301L, topic, language, "stars", "desc", true, 50, NOW, NOW);
  }

  private static TopicRun run(
      long id, long watchId, LocalDate businessDate, Integer position, int totalCount) {
    Instant snapshotAt = businessDate.atStartOfDay().toInstant(java.time.ZoneOffset.UTC);
    return new TopicRun(
        id,
        watchId,
        301L,
        businessDate,
        TopicRunStatus.SUCCESS,
        0,
        null,
        null,
        null,
        snapshotAt,
        snapshotAt,
        snapshotAt,
        totalCount,
        position,
        null,
        null);
  }

  private static TopicResult result(long runId, long githubRepositoryId, int position) {
    return new TopicResult(
        null,
        runId,
        position,
        githubRepositoryId,
        "acme/repo",
        "acme",
        1,
        0,
        0,
        "Java",
        null,
        "https://github.com/acme/repo");
  }

  private static Repository repository(long id) {
    return new Repository(
        id,
        301L,
        10L,
        "demo",
        "acme/demo",
        "demo",
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        1,
        0,
        0,
        0,
        0,
        true,
        NOW,
        NOW,
        NOW,
        NOW,
        null,
        null,
        NOW,
        NOW);
  }
}
