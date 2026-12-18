package com.kholodilin.repogrowth.collection.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.spy;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.ErrorCode;
import com.kholodilin.collector.contracts.CollectorProtocol.Failure;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytes;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytesObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.repository.GitHubOwnerJdbcRepository;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.collection.model.IngestionCollectionTaskRow;
import com.kholodilin.repogrowth.collection.repository.CollectorHistoryStore;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.credentials.service.DiscoveredRepositoryCredentials;
import com.kholodilin.repogrowth.credentials.service.OwnerGitHubAccessService;
import com.kholodilin.repogrowth.credentials.service.UserGitHubAccessService;
import com.kholodilin.repogrowth.events.service.GrowthEventApply;
import com.kholodilin.repogrowth.search.service.SearchRankApply;
import com.kholodilin.repogrowth.stats.service.LanguageSnapshotApply;
import com.kholodilin.repogrowth.stats.service.StatsSnapshotApply;
import com.kholodilin.repogrowth.topics.service.TopicRankApply;
import com.kholodilin.repogrowth.topics.service.TopicWatchSync;
import com.kholodilin.repogrowth.traffic.service.TrafficSnapshotApply;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class CollectorHistoryApplierTest {

  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final long REPOSITORY_ID = 42L;

  private CollectorHistoryStore history;
  private CatalogSnapshotApply catalog;
  private TrafficSnapshotApply traffic;
  private StatsSnapshotApply stats;
  private TopicWatchSync watches;
  private GrowthEventApply growthEvents;
  private LanguageSnapshotApply languages;
  private SearchRankApply searchRanks;
  private TopicRankApply topicRanks;
  private CredentialVault credentials;
  private CollectorHistoryApplier applier;
  private OwnerGitHubAccessService ownerAccess;

  @BeforeEach
  void setUp() {
    history = mock(CollectorHistoryStore.class);
    catalog =
        spy(
            new CatalogSnapshotApply(
                mock(RepositoryJdbcRepository.class), mock(GitHubOwnerJdbcRepository.class)));
    traffic = mock(TrafficSnapshotApply.class);
    stats = mock(StatsSnapshotApply.class);
    watches = mock(TopicWatchSync.class);
    growthEvents = mock(GrowthEventApply.class);
    languages = mock(LanguageSnapshotApply.class);
    searchRanks = mock(SearchRankApply.class);
    topicRanks = mock(TopicRankApply.class);
    credentials = mock(CredentialVault.class);
    ownerAccess = mock(OwnerGitHubAccessService.class);
    @SuppressWarnings("unchecked")
    ObjectProvider<DiscoveredRepositoryCredentials> discoveredCredentials =
        mock(ObjectProvider.class);
    DiscoveryResultApplier discovery =
        new DiscoveryResultApplier(catalog, mock(PublicationService.class), discoveredCredentials);
    SuccessfulCollectionDispatcher success =
        new SuccessfulCollectionDispatcher(discovery, growthEvents, languages);
    @SuppressWarnings("unchecked")
    ObjectProvider<OwnerGitHubAccessService> ownerProvider = mock(ObjectProvider.class);
    when(ownerProvider.getIfAvailable()).thenReturn(ownerAccess);
    @SuppressWarnings("unchecked")
    ObjectProvider<com.kholodilin.repogrowth.credentials.service.UserGitHubAccessService>
        userProvider = mock(ObjectProvider.class);
    when(userProvider.getIfAvailable()).thenReturn(null);
    @SuppressWarnings("unchecked")
    ObjectProvider<CredentialVault> credentialProvider = mock(ObjectProvider.class);
    when(credentialProvider.getIfAvailable()).thenReturn(credentials);
    applier =
        new CollectorHistoryApplier(
            mock(PublicationService.class),
            ownerProvider,
            userProvider,
            history,
            catalog,
            traffic,
            stats,
            languages,
            Clock.fixed(NOW, ZoneOffset.UTC),
            watches,
            searchRanks,
            topicRanks,
            credentialProvider,
            success);
  }

  @Test
  void accessCheckDelegatesWithoutTouchingCatalogHistory() {
    UUID taskPublic = UUID.randomUUID();
    IngestionCollectionTaskRow task = taskMap(taskPublic);
    var job = job(TaskType.CHECK_GITHUB_ACCESS);
    var result =
        successResult(
            TaskType.CHECK_GITHUB_ACCESS,
            Snapshot.of(NOW, true, Map.of(), null, List.of(), List.of(), List.of(), null, null));

    applier.apply(task, job, result);

    verify(ownerAccess).applyCheckResult(taskPublic, result);
    verify(catalog, never()).applyStats(anyLong(), any());
    verifyNoInteractions(history, traffic, stats);
  }

  @Test
  void trafficPermissionFailureMarksCatalogAndRecordsLegacyOutcome() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.TRAFFIC);
    var result = failedResult(TaskType.TRAFFIC, ErrorCode.PERMISSION_DENIED, "denied");

    applier.apply(task, job, result);

    verify(catalog).setTrafficPermissionMissing(REPOSITORY_ID, true);
    verify(history).ensureLegacyRun(REPOSITORY_ID, job.businessDate());
    verify(history)
        .upsertLegacyJob(
            anyLong(),
            eq(REPOSITORY_ID),
            eq("TRAFFIC"),
            eq(job.businessDate()),
            eq("FAILED"),
            anyString(),
            anyString());
  }

  @Test
  void discoverFailureIsIgnoredWithoutLegacyRows() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.DISCOVER_REPOSITORIES);
    var result =
        failedResult(TaskType.DISCOVER_REPOSITORIES, ErrorCode.SOURCE_UNAVAILABLE, "missing");

    applier.apply(task, job, result);

    verifyNoInteractions(history, catalog, traffic);
  }

  @Test
  void discoverCancellationIsIgnoredWithoutLegacyRows() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.DISCOVER_REPOSITORIES);
    var result = cancelledResult(TaskType.DISCOVER_REPOSITORIES);

    applier.apply(task, job, result);

    verifyNoInteractions(history, catalog, traffic);
  }

  @Test
  void cancelledTrafficRecordsLegacyFailureWithoutMarkingPermissionMissing() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.TRAFFIC);
    var result = cancelledResult(TaskType.TRAFFIC);

    applier.apply(task, job, result);

    verify(catalog, never()).setTrafficPermissionMissing(anyLong(), anyBoolean());
    verify(history).ensureLegacyRun(REPOSITORY_ID, job.businessDate());
  }

  @Test
  void successfulTrafficClearsPermissionFlag() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.TRAFFIC);
    var snapshot = statsSnapshot(observation(), Map.of(), null);
    var result = successResult(TaskType.TRAFFIC, snapshot);

    applier.apply(task, job, result);

    verify(traffic).applyTraffic(REPOSITORY_ID, snapshot);
    verify(catalog).setTrafficPermissionMissing(REPOSITORY_ID, false);
    verify(history).ensureLegacyRun(REPOSITORY_ID, job.businessDate());
  }

  /** U31 — CANCELLED and FAILED share one terminal history state for the same task. */
  @Test
  void cancelledAndFailedStatsRecordTheSameTerminalHistoryState() {
    when(history.ensureLegacyRun(anyLong(), any())).thenReturn(9L);
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.STATS);

    applier.apply(task, job, failedResult(TaskType.STATS, ErrorCode.SOURCE_UNAVAILABLE, "down"));
    applier.apply(task, job, cancelledResult(TaskType.STATS));

    verify(history, times(2))
        .upsertLegacyJob(
            eq(9L),
            eq(REPOSITORY_ID),
            eq("REPOSITORY_STATS"),
            eq(job.businessDate()),
            eq("FAILED"),
            any(),
            any());
  }

  @Test
  void searchRankFailureRoutesToSearchRankApply() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.SEARCH_QUERY);
    when(history.targetKeyForTask(7L)).thenReturn("query:11");
    when(history.ensureLegacyRun(REPOSITORY_ID, job.businessDate())).thenReturn(9L);
    var result = failedResult(TaskType.SEARCH_QUERY, ErrorCode.SOURCE_UNAVAILABLE, "rank failed");

    applier.apply(task, job, result);

    verify(searchRanks)
        .applyFailure(
            eq(11L), eq(REPOSITORY_ID), eq(job), eq("SOURCE_UNAVAILABLE"), eq("rank failed"));
    verify(history)
        .upsertLegacyJob(
            eq(9L),
            eq(REPOSITORY_ID),
            eq("SEARCH_QUERY"),
            eq(job.businessDate()),
            eq("FAILED"),
            eq("SOURCE_UNAVAILABLE"),
            eq("rank failed"));
    verify(history).refreshLegacyRun(9L);
  }

  @Test
  void topicWatchFailureRoutesToTopicRankApply() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.TOPIC_WATCH);
    when(history.targetKeyForTask(7L)).thenReturn("watch:11");
    var result = failedResult(TaskType.TOPIC_WATCH, ErrorCode.SOURCE_UNAVAILABLE, "topic failed");

    applier.apply(task, job, result);

    verify(topicRanks)
        .applyFailure(
            eq(11L), eq(REPOSITORY_ID), eq(job), eq("SOURCE_UNAVAILABLE"), eq("topic failed"));
    verify(searchRanks, never()).applyFailure(anyLong(), anyLong(), any(), any(), any());
  }

  @Test
  void accessCheckUsesJobIdWhenPublicIdMissingAndDelegatesToUserAccess() {
    UserGitHubAccessService userAccess = mock(UserGitHubAccessService.class);
    @SuppressWarnings("unchecked")
    ObjectProvider<OwnerGitHubAccessService> ownerProvider = mock(ObjectProvider.class);
    when(ownerProvider.getIfAvailable()).thenReturn(null);
    @SuppressWarnings("unchecked")
    ObjectProvider<UserGitHubAccessService> userProvider = mock(ObjectProvider.class);
    when(userProvider.getIfAvailable()).thenReturn(userAccess);
    @SuppressWarnings("unchecked")
    ObjectProvider<CredentialVault> credentialProvider = mock(ObjectProvider.class);
    when(credentialProvider.getIfAvailable()).thenReturn(credentials);
    CollectorHistoryApplier accessApplier =
        new CollectorHistoryApplier(
            mock(PublicationService.class),
            ownerProvider,
            userProvider,
            history,
            catalog,
            traffic,
            stats,
            languages,
            Clock.fixed(NOW, ZoneOffset.UTC),
            watches,
            searchRanks,
            topicRanks,
            credentialProvider,
            new SuccessfulCollectionDispatcher(
                new DiscoveryResultApplier(
                    catalog, mock(PublicationService.class), mock(ObjectProvider.class)),
                growthEvents,
                languages));
    var job = job(TaskType.CHECK_GITHUB_ACCESS);
    var result =
        successResult(
            TaskType.CHECK_GITHUB_ACCESS,
            Snapshot.of(NOW, true, Map.of(), null, List.of(), List.of(), List.of(), null, null));

    accessApplier.apply(taskMap(null), job, result);

    verify(userAccess).applyCheckResult(job.jobId(), result);
    verifyNoInteractions(ownerAccess);
  }

  @Test
  void revokedBindingBetweenFetchAndApplyDoesNotStoreRanks() {
    AuthorizationScope issued = new AuthorizationScope("ctx-old", "pat-old");
    when(credentials.activeBinding(REPOSITORY_ID)).thenReturn(Optional.empty());
    JobRequest job = authorizedSearch(issued);
    Snapshot snapshot =
        Snapshot.of(
            NOW,
            true,
            Map.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(
                new RankedRepository(
                    "1", "o/r", 1, 1, 0, "o", null, null, null, null, null, null, true)),
            1L,
            1);

    applier.apply(taskMap(null), job, successResult(TaskType.SEARCH_QUERY, snapshot));

    verify(searchRanks)
        .applyFailure(eq(11L), eq(REPOSITORY_ID), eq(job), eq("ACCESS_REVOKED"), anyString());
    verify(searchRanks, never()).applySuccess(anyLong(), anyLong(), any(), any());
    verify(history, never()).insertHistoryMapping(anyLong(), anyString(), anyLong());
  }

  @Test
  void rotatedBindingDoesNotStoreTopicRanks() {
    AuthorizationScope issued = new AuthorizationScope("ctx-old", "pat-old");
    when(credentials.activeBinding(REPOSITORY_ID))
        .thenReturn(Optional.of(new AuthorizationScope("ctx-new", "pat-new")));
    JobRequest job = authorizedTopic(issued);

    applier.apply(
        taskMap(null),
        job,
        successResult(
            TaskType.TOPIC_WATCH,
            Snapshot.of(NOW, true, Map.of(), null, List.of(), List.of(), List.of(), null, null)));

    verify(topicRanks)
        .applyFailure(eq(11L), eq(REPOSITORY_ID), eq(job), eq("ACCESS_REVOKED"), anyString());
    verify(topicRanks, never()).applySuccess(anyLong(), anyLong(), any(), any());
  }

  @Test
  void matchingBindingStillStoresSearchRanks() {
    AuthorizationScope issued = new AuthorizationScope("ctx", "pat");
    when(credentials.activeBinding(REPOSITORY_ID)).thenReturn(Optional.of(issued));
    when(searchRanks.applySuccess(anyLong(), anyLong(), any(), any())).thenReturn(9L);
    JobRequest job = authorizedSearch(issued);

    applier.apply(
        taskMap(null),
        job,
        successResult(
            TaskType.SEARCH_QUERY,
            Snapshot.of(NOW, true, Map.of(), null, List.of(), List.of(), List.of(), null, null)));

    verify(searchRanks).applySuccess(eq(11L), eq(REPOSITORY_ID), eq(job), any());
    verify(history).insertHistoryMapping(7L, "SEARCH_QUERY", 9L);
  }

  @Test
  void statsSuccessAppliesDailyMetrics() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.STATS);
    var snapshot = statsSnapshot(observation(), Map.of(Metric.CONTRIBUTORS, 3L), List.of("alice"));
    doReturn(Optional.of(repository())).when(catalog).findById(REPOSITORY_ID);
    doReturn(new CatalogSnapshotApply.StatsApplyResult(REPOSITORY_ID, observation(), List.of()))
        .when(catalog)
        .applyStats(REPOSITORY_ID, snapshot);

    applier.apply(task, job, successResult(TaskType.STATS, snapshot));

    verify(stats)
        .applyDaily(
            eq(REPOSITORY_ID),
            eq(job.businessDate()),
            anyInt(),
            any(),
            anyInt(),
            anyInt(),
            anyInt(),
            eq(List.of("alice")));
    verify(watches).sync(REPOSITORY_ID);
    verify(history).ensureLegacyRun(REPOSITORY_ID, job.businessDate());
  }

  @Test
  void languagesSuccessWritesSnapshotHeaderAndLegacyOutcome() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.LANGUAGES);
    var snapshot =
        new Snapshot(
            NOW,
            true,
            Map.of(),
            null,
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            null,
            List.of(),
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            0,
            List.of(),
            new LanguageBytesObservation(List.of(new LanguageBytes("Java", 12L))),
            null);
    var result = successResult(TaskType.LANGUAGES, snapshot);

    applier.apply(task, job, result);

    verify(languages)
        .applySuccess(REPOSITORY_ID, result.eventId().toString(), NOW, snapshot.languages());
    verify(history)
        .upsertSnapshotHeader(
            REPOSITORY_ID, "LANGUAGES", job.businessDate(), snapshot.observedAt());
    verify(history).ensureLegacyRun(REPOSITORY_ID, job.businessDate());
  }

  @Test
  void statsPermissionDeniedDoesNotMarkTrafficPermissionMissing() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.STATS);
    var result = failedResult(TaskType.STATS, ErrorCode.PERMISSION_DENIED, "stats denied");

    applier.apply(task, job, result);

    verify(catalog, never()).setTrafficPermissionMissing(anyLong(), anyBoolean());
    verify(history).ensureLegacyRun(REPOSITORY_ID, job.businessDate());
  }

  @Test
  void languagesFailureRecordsApplyFailureWithoutClearingTrafficFlag() {
    IngestionCollectionTaskRow task = taskMap(null);
    var job = job(TaskType.LANGUAGES);
    var result = failedResult(TaskType.LANGUAGES, ErrorCode.SOURCE_UNAVAILABLE, "languages down");

    applier.apply(task, job, result);

    verify(languages).applyFailure(REPOSITORY_ID, NOW, "SOURCE_UNAVAILABLE", "languages down");
    verify(catalog, never()).setTrafficPermissionMissing(anyLong(), anyBoolean());
    verify(history).ensureLegacyRun(REPOSITORY_ID, job.businessDate());
  }

  private IngestionCollectionTaskRow taskMap(UUID publicId) {
    return new IngestionCollectionTaskRow(
        7L, 1L, publicId, REPOSITORY_ID, null, "RUNNING", "query:11", "{}");
  }

  private static JobRequest authorizedSearch(AuthorizationScope authority) {
    return authorizedRank(TaskType.SEARCH_QUERY, authority);
  }

  private static JobRequest authorizedTopic(AuthorizationScope authority) {
    return authorizedRank(TaskType.TOPIC_WATCH, authority);
  }

  private static JobRequest authorizedRank(TaskType type, AuthorizationScope authority) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.parse("2026-06-01"),
        1,
        new Parameters(
            type == TaskType.SEARCH_QUERY ? "stars:>1" : null,
            type == TaskType.TOPIC_WATCH ? "java" : null,
            null,
            50,
            "stars",
            "desc",
            true),
        "rgm-results",
        NOW.plusSeconds(3600),
        authority);
  }

  private static JobRequest job(TaskType type) {
    UUID requestId = UUID.randomUUID();
    UUID jobId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    LocalDate date = LocalDate.parse("2026-06-01");
    Instant deadline = NOW.plusSeconds(3600);
    AuthorizationScope authority =
        new AuthorizationScope(UUID.randomUUID().toString(), "github-main");
    RepositoryTarget target = new RepositoryTarget("202", "owner", "repo");
    return switch (type) {
      case DISCOVER_REPOSITORIES ->
          new JobRequest(
              VERSION,
              requestId,
              jobId,
              attemptId,
              type,
              null,
              date,
              1,
              Parameters.repository(),
              "rgm-results",
              deadline,
              authority);
      case CHECK_GITHUB_ACCESS ->
          new JobRequest(
              VERSION,
              requestId,
              jobId,
              attemptId,
              type,
              null,
              date,
              1,
              new Parameters("orbit", null, null, 50, null, null, true),
              "rgm-results",
              deadline,
              authority);
      case SEARCH_QUERY ->
          new JobRequest(
              VERSION,
              requestId,
              jobId,
              attemptId,
              type,
              target,
              date,
              1,
              new Parameters("stars:>1", null, null, 50, "stars", "desc", true),
              "rgm-results",
              deadline);
      case TOPIC_WATCH ->
          new JobRequest(
              VERSION,
              requestId,
              jobId,
              attemptId,
              type,
              target,
              date,
              1,
              new Parameters(null, "java", null, 50, "stars", "desc", true),
              "rgm-results",
              deadline);
      default ->
          new JobRequest(
              VERSION,
              requestId,
              jobId,
              attemptId,
              type,
              target,
              date,
              1,
              Parameters.repository(),
              "rgm-results",
              deadline);
    };
  }

  private static ResultDelivery successResult(TaskType type, Snapshot snapshot) {
    return new ResultDelivery(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        "202",
        JobState.SUCCEEDED,
        snapshot,
        null);
  }

  private static ResultDelivery failedResult(TaskType type, ErrorCode code, String message) {
    return new ResultDelivery(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        "202",
        JobState.FAILED,
        null,
        new Failure(code, false, message, null));
  }

  private static ResultDelivery cancelledResult(TaskType type) {
    ResultDelivery result = mock(ResultDelivery.class);
    when(result.status()).thenReturn(JobState.CANCELLED);
    when(result.failure())
        .thenReturn(new Failure(ErrorCode.SOURCE_UNAVAILABLE, false, "cancelled", null));
    when(result.type()).thenReturn(type);
    return result;
  }

  private static Repository repository() {
    return new Repository(
        REPOSITORY_ID,
        202L,
        1L,
        "repo",
        "owner/repo",
        "d",
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        10,
        1,
        2,
        0,
        0,
        true,
        NOW,
        NOW,
        NOW,
        NOW,
        NOW,
        NOW,
        NOW,
        NOW);
  }

  private static Snapshot statsSnapshot(
      RepositoryObservation repository, Map<Metric, Long> metrics, List<String> contributors) {
    return new Snapshot(
        NOW,
        true,
        metrics,
        contributors,
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        repository,
        List.of(),
        null,
        null,
        null,
        null,
        false,
        false,
        false,
        null,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        0,
        List.of(),
        null,
        null);
  }

  private static RepositoryObservation observation() {
    return new RepositoryObservation(
        "202",
        "demo",
        "owner/repo",
        "d",
        false,
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        10L,
        1L,
        2L,
        0L,
        "https://github.com/owner/repo",
        NOW,
        NOW,
        NOW,
        null,
        List.of(),
        null,
        null);
  }
}
