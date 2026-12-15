package com.kholodilin.repogrowth.collection.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.collection.model.ActiveCollectionRequestRef;
import com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow;
import com.kholodilin.repogrowth.collection.model.CancellableSearchTaskRow;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.RepositoryWithOwner;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import com.kholodilin.repogrowth.collection.service.CollectionRequestService.Created;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.CollectorSearchSettings;
import com.kholodilin.repogrowth.common.model.PriorTrackedRank;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.events.model.GrowthEventSetting;
import com.kholodilin.repogrowth.events.service.GrowthEventApply;
import com.kholodilin.repogrowth.search.model.SearchQuery;
import com.kholodilin.repogrowth.search.service.SearchCollectionSupport;
import com.kholodilin.repogrowth.topics.model.TopicWatch;
import com.kholodilin.repogrowth.topics.service.TopicWatchSync;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class CollectionRequestServiceRefreshTest {

  private static final LocalDate DATE = LocalDate.parse("2026-06-01");
  private static final long REPOSITORY_ID = 42L;
  private static final AuthorizationScope AUTH =
      new AuthorizationScope(UUID.randomUUID().toString(), "owner-7");

  private CollectionRequests requests;
  private TransactionTemplate tx;
  private OrchestrationSettings settings;
  private CatalogSnapshotApply catalog;
  private SearchCollectionSupport searchQueries;
  private TopicWatchSync watchSync;
  private GrowthEventApply growthEvents;
  private JsonMapper json;
  private CredentialVault credentialVault;
  private CollectionCredentialGate credentialGate;
  private CollectionRequestCreation creation;
  private ObjectProvider<CredentialVault> vaultProvider;
  private CollectionRequestService service;

  @BeforeEach
  void setUp() {
    requests = mock(CollectionRequests.class);
    tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, org.springframework.transaction.support.TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    doAnswer(
            inv -> {
              inv.getArgument(0, java.util.function.Consumer.class)
                  .accept(new SimpleTransactionStatus());
              return null;
            })
        .when(tx)
        .executeWithoutResult(any());
    catalog = mock(CatalogSnapshotApply.class);
    searchQueries = mock(SearchCollectionSupport.class);
    watchSync = mock(TopicWatchSync.class);
    growthEvents = mock(GrowthEventApply.class);
    json = JsonMapper.builder().build();
    credentialVault = mock(CredentialVault.class);
    settings = orchestrationSettings();
    when(searchQueries.listByRepository(anyLong())).thenReturn(List.of());
    when(searchQueries.priorSuccessfulRank(anyLong(), anyLong()))
        .thenReturn(PriorTrackedRank.none());
    when(watchSync.priorSuccessfulRank(anyLong())).thenReturn(PriorTrackedRank.none());
    when(watchSync.listByRepository(anyLong())).thenReturn(List.of());
    when(watchSync.listEnabledByRepository(anyLong(), anyBoolean())).thenReturn(List.of());
    when(growthEvents.ensureDefaults(anyLong()))
        .thenReturn(
            List.of(
                new GrowthEventSetting(
                    REPOSITORY_ID, "RELEASE", true, Instant.EPOCH, Instant.EPOCH)));
    vaultProvider = mock(ObjectProvider.class);
    when(vaultProvider.getIfAvailable()).thenReturn(credentialVault);
    @SuppressWarnings("unchecked")
    ObjectProvider<CollectorNodeEligibility> eligibilityProvider = mock(ObjectProvider.class);
    when(eligibilityProvider.getIfAvailable()).thenReturn(null);
    credentialGate = new CollectionCredentialGate(vaultProvider, eligibilityProvider);
    creation =
        new CollectionRequestCreation(
            requests,
            settings,
            searchQueries,
            watchSync,
            growthEvents,
            json,
            new CollectorSearchSettings("best_match", "desc"),
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));
    service =
        new CollectionRequestService(
            requests,
            tx,
            settings,
            catalog,
            searchQueries,
            watchSync,
            growthEvents,
            json,
            new CollectorSearchSettings("best_match", "desc"),
            creation,
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));
    when(credentialVault.scope(REPOSITORY_ID)).thenReturn(AUTH);
    when(credentialVault.discoveryScope(anyString())).thenReturn(AUTH);
  }

  @Test
  void refreshWithoutAVaultNeverBuildsAnUnauthorizedDiscoverJob() {
    when(vaultProvider.getIfAvailable()).thenReturn(null);
    when(requests.discoverySeedRepositoryIds()).thenReturn(List.of());

    assertThatThrownBy(() -> service.refresh(DATE))
        .isInstanceOf(ApiException.class)
        .hasMessage("Configure a credential before refreshing repositories");
  }

  @Test
  void nullSearchSettingsDefaultToBestMatch() {
    CollectionRequestService withDefaults =
        new CollectionRequestService(
            requests,
            tx,
            settings,
            catalog,
            searchQueries,
            watchSync,
            growthEvents,
            json,
            null,
            creation,
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));
    var configured =
        (CollectorSearchSettings) ReflectionTestUtils.invokeMethod(withDefaults, "searchOrDefault");
    assertThat(configured.sortModeLabel()).isEqualTo("best_match");
  }

  @Test
  void refreshUsesDiscoverySeedsWhenPresent() {
    when(requests.discoverySeedRepositoryIds()).thenReturn(List.of(REPOSITORY_ID));
    stubRepositoryCreate();

    List<Created> created = service.refresh(DATE);

    assertThat(created).hasSize(1);
    assertThat(created.getFirst().coalesced()).isFalse();
    verify(requests, atLeastOnce())
        .insertTask(
            any(),
            anyLong(),
            eq(REPOSITORY_ID),
            eq(TaskType.DISCOVER_REPOSITORIES.name()),
            eq("repository"),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void refreshFiltersSeedsByAllowedOwners() {
    when(requests.discoverySeedRepositoryIds()).thenReturn(List.of(REPOSITORY_ID, 99L));
    when(catalog.findById(REPOSITORY_ID)).thenReturn(Optional.of(repository(REPOSITORY_ID, 7L)));
    when(catalog.findById(99L)).thenReturn(Optional.of(repository(99L, 3L)));
    stubRepositoryCreate();

    List<Created> created = service.refresh(DATE, Set.of(7L));

    assertThat(created).hasSize(1);
  }

  @Test
  void refreshDiscoversFromVaultCredentialRefsWhenNoSeedsExist() {
    when(requests.discoverySeedRepositoryIds()).thenReturn(List.of());
    when(requests.activeCredentialRefs()).thenReturn(List.of("owner-7", "user-3", "owner-9"));
    when(catalog.findById(anyLong())).thenReturn(Optional.empty());
    stubCredentialDiscoveryInsert();

    List<Created> created = service.refresh(DATE, Set.of(7L));

    assertThat(created).hasSize(1);
    verify(credentialVault).discoveryScope("owner-7");
    verify(requests, never()).insertCredentialRequest(any(), any(), eq("user-3"));
  }

  @Test
  void refreshForCredentialCreatesDiscoveryRequest() {
    stubCredentialDiscoveryInsert();

    Created created = service.refreshForCredential("owner-7", DATE);

    assertThat(created.coalesced()).isFalse();
    verify(requests).insertCredentialRequest(any(), eq(DATE), eq("owner-7"));
    verify(requests)
        .insertDiscoverTask(
            any(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any(),
            any(),
            eq("owner-7"));
  }

  @Test
  void createCredentialDiscoveryAppendsWhenDiscoverTasksAreMissing() {
    UUID publicId = UUID.randomUUID();
    var existing = new ActiveCollectionRequestRef(88L, publicId);
    when(requests.activeCredentialDiscovery("owner-7")).thenReturn(List.of(existing));
    when(requests.countDiscoverTasks(88L)).thenReturn(0L);
    when(requests.firstDispatchPayload(88L)).thenReturn(json.writeValueAsString(parentEnvelope()));
    when(requests.nodeIdForAttempt(any())).thenReturn(5L);
    when(requests.insertDiscoverTask(
            any(),
            eq(88L),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any(),
            any(),
            anyString()))
        .thenReturn(91L);

    Created created = service.refreshForCredential("owner-7", DATE);

    assertThat(created.coalesced()).isTrue();
    verify(requests).insertAttempt(any(), eq(91L), eq(5L));
    verify(requests).insertDispatchForNode(any(), eq(5L), anyString(), any());
  }

  @Test
  void manualForCredentialUsesExplicitDiscoveryScope() {
    stubRepositoryCreate();
    AuthorizationScope explicit =
        new AuthorizationScope(UUID.randomUUID().toString(), "membership");
    when(credentialVault.discoveryScope("membership")).thenReturn(explicit);

    Created created = service.manualForCredential(REPOSITORY_ID, DATE, "membership");

    assertThat(created.coalesced()).isFalse();
    verify(credentialVault).discoveryScope("membership");
    verify(credentialVault, never()).scope(REPOSITORY_ID);
  }

  @Test
  void scheduledCreatesRepositoryWorkAndCountsEnabledWatchesAndQueries() {
    when(catalog.findTracked()).thenReturn(List.of(repository(REPOSITORY_ID, 7L)));
    SearchQuery enabled =
        new SearchQuery(5L, REPOSITORY_ID, "q", "stars:>1", true, 30, Instant.EPOCH, Instant.EPOCH);
    when(searchQueries.listByRepository(REPOSITORY_ID)).thenReturn(List.of(enabled));
    TopicWatch watch =
        new TopicWatch(
            9L,
            REPOSITORY_ID,
            "spring",
            null,
            "stars",
            "desc",
            true,
            30,
            Instant.EPOCH,
            Instant.EPOCH);
    when(watchSync.listByRepository(REPOSITORY_ID)).thenReturn(List.of(watch));
    stubRepositoryCreate();

    var counts = service.scheduled(DATE, "evening");

    assertThat(counts.repositories()).isEqualTo(1);
    assertThat(counts.queries()).isEqualTo(1);
    assertThat(counts.watches()).isEqualTo(1);
    verify(requests)
        .insertRepositoryRequest(
            any(), eq(REPOSITORY_ID), eq("SCHEDULED"), contains("scheduled:"), eq(DATE));
  }

  @Test
  void cancelSearchCancelsOpenTasksAndIdleRequests() {
    when(requests.searchTaskRequestIds(55L)).thenReturn(List.of(90L));
    UUID attemptId = UUID.randomUUID();
    var task = new CancellableSearchTaskRow(201L, attemptId);
    when(requests.openSearchTasks(90L, 55L)).thenReturn(List.of(task));

    service.cancelSearch(55L);

    verify(requests).lockRequest(90L);
    verify(requests).cancelTask(201L);
    verify(requests).cancelAttempt(attemptId);
    verify(requests)
        .blockDispatch(eq(attemptId), eq(OrchestrationStates.LAST_ERROR_DEFINITION_DELETED));
    verify(requests).cancelRequestIfIdle(90L);
  }

  @Test
  void searchCommandEnqueuesEnabledQuery() {
    SearchQuery query =
        new SearchQuery(
            55L, REPOSITORY_ID, "q", "topic:spring", true, 10, Instant.EPOCH, Instant.EPOCH);
    when(searchQueries.require(55L)).thenReturn(query);
    when(requests.searchPublic(55L)).thenReturn(true);
    stubRepositoryCreate();

    Created created = service.searchCommand(55L, DATE);

    assertThat(created.coalesced()).isFalse();
    verify(requests, atLeastOnce())
        .insertTask(
            any(),
            anyLong(),
            eq(REPOSITORY_ID),
            eq(TaskType.SEARCH_QUERY.name()),
            eq("query:55"),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void searchAllCommandRejectsRepositoriesWithoutEnabledQueries() {
    when(searchQueries.listByRepository(REPOSITORY_ID)).thenReturn(List.of());

    assertThatThrownBy(() -> service.searchAllCommand(REPOSITORY_ID, DATE))
        .isInstanceOf(ApiException.class)
        .hasMessage("No enabled search queries");
  }

  @Test
  void topicCommandEnqueuesWatchTask() {
    TopicWatch watch =
        new TopicWatch(
            8L,
            REPOSITORY_ID,
            "kotlin",
            null,
            "stars",
            "desc",
            true,
            20,
            Instant.EPOCH,
            Instant.EPOCH);
    when(watchSync.requireWatch(8L)).thenReturn(watch);
    when(requests.topicsPublic(REPOSITORY_ID)).thenReturn(true);
    stubRepositoryCreate();

    Created created = service.topicCommand(8L, DATE);

    assertThat(created.coalesced()).isFalse();
    verify(requests, atLeastOnce())
        .insertTask(
            any(),
            anyLong(),
            eq(REPOSITORY_ID),
            eq(TaskType.TOPIC_WATCH.name()),
            eq("watch:8"),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void topicsCommandSyncsAndEnqueuesEnabledWatches() {
    TopicWatch watch =
        new TopicWatch(
            11L,
            REPOSITORY_ID,
            "rust",
            null,
            "stars",
            "desc",
            true,
            20,
            Instant.EPOCH,
            Instant.EPOCH);
    when(watchSync.listEnabledByRepository(REPOSITORY_ID, true)).thenReturn(List.of(watch));
    when(requests.topicsPublic(REPOSITORY_ID)).thenReturn(false);
    stubRepositoryCreate();

    Created created = service.topicsCommand(REPOSITORY_ID, "all", DATE);

    assertThat(created.coalesced()).isFalse();
    verify(watchSync, atLeastOnce()).sync(REPOSITORY_ID);
  }

  @Test
  void topicsCommandRejectsUnsupportedScopes() {
    assertThatThrownBy(() -> service.topicsCommand(REPOSITORY_ID, "per-language", DATE))
        .isInstanceOf(ApiException.class)
        .hasMessage("Topic scope must be all or language");
  }

  @Test
  void repairIncompatibleSearchSortTipsAppendsDatedSearchTasks() {
    CollectionRequestService starsService =
        new CollectionRequestService(
            requests,
            tx,
            settings,
            catalog,
            searchQueries,
            watchSync,
            growthEvents,
            json,
            new CollectorSearchSettings("stars", "desc"),
            creation,
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));
    when(requests.activeRequest(REPOSITORY_ID))
        .thenReturn(List.of(new ActiveRequestScheduleRow(77L, DATE.minusDays(1))));
    LocalDate tip = DATE.minusDays(2);
    when(requests.incompatibleSearchTipDates(REPOSITORY_ID, DATE.minusDays(14), DATE))
        .thenReturn(List.of(tip));
    SearchQuery query =
        new SearchQuery(
            12L, REPOSITORY_ID, "q", "stars:>1", true, 30, Instant.EPOCH, Instant.EPOCH);
    when(searchQueries.listByRepository(REPOSITORY_ID)).thenReturn(List.of(query));
    when(requests.needsStarsRepair(12L, tip)).thenReturn(true);
    when(requests.latestTask(eq(77L), anyString(), anyString())).thenReturn(Optional.empty());
    when(requests.firstDispatchPayload(77L)).thenReturn(json.writeValueAsString(parentEnvelope()));
    when(requests.nodeIdForAttempt(any())).thenReturn(3L);
    when(requests.insertTask(
            any(),
            eq(77L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(300L);
    stubRepositoryCreate();

    starsService.manual(REPOSITORY_ID, DATE);

    verify(requests, atLeastOnce())
        .insertTask(
            any(),
            eq(77L),
            eq(REPOSITORY_ID),
            eq(TaskType.SEARCH_QUERY.name()),
            eq("query:12@" + tip),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void scheduledUsesDailySlotWhenUnsetAndCountsDisabledDefinitions() {
    when(catalog.findTracked()).thenReturn(List.of(repository(REPOSITORY_ID, 7L)));
    SearchQuery disabled =
        new SearchQuery(
            5L, REPOSITORY_ID, "q", "stars:>1", false, 30, Instant.EPOCH, Instant.EPOCH);
    when(searchQueries.listByRepository(REPOSITORY_ID)).thenReturn(List.of(disabled));
    TopicWatch disabledWatch =
        new TopicWatch(
            9L,
            REPOSITORY_ID,
            "spring",
            null,
            "stars",
            "desc",
            false,
            30,
            Instant.EPOCH,
            Instant.EPOCH);
    when(watchSync.listByRepository(REPOSITORY_ID)).thenReturn(List.of(disabledWatch));
    stubRepositoryCreate();

    var counts = service.scheduled(DATE, null);

    assertThat(counts.queries()).isZero();
    assertThat(counts.watches()).isZero();
    verify(requests)
        .insertRepositoryRequest(
            any(), eq(REPOSITORY_ID), eq("SCHEDULED"), contains(":daily"), eq(DATE));
  }

  @Test
  void refreshCredentialFiltersRejectUnknownOwnerRefs() {
    when(requests.discoverySeedRepositoryIds()).thenReturn(List.of());
    when(requests.activeCredentialRefs())
        .thenReturn(java.util.Arrays.asList(null, "owner-nope", "github-app", "owner-7"));
    stubCredentialDiscoveryInsert();

    List<Created> created = service.refresh(DATE, Set.of(7L));

    assertThat(created).hasSize(1);
    verify(credentialVault).discoveryScope("owner-7");
  }

  @Test
  void refreshOwnerFilterSkipsMissingCatalogRows() {
    when(requests.discoverySeedRepositoryIds()).thenReturn(List.of(REPOSITORY_ID));
    when(catalog.findById(REPOSITORY_ID)).thenReturn(Optional.empty());
    assertThat(service.refresh(DATE, Set.of(7L))).isEmpty();
  }

  @Test
  void refreshForCredentialAndManualRequireVaultAndNonBlankRef() {
    when(vaultProvider.getIfAvailable()).thenReturn(null);
    assertThatThrownBy(() -> service.refreshForCredential("owner-7", DATE))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.manualForCredential(REPOSITORY_ID, DATE, "owner-7"))
        .isInstanceOf(ApiException.class);

    when(vaultProvider.getIfAvailable()).thenReturn(credentialVault);
    assertThatThrownBy(() -> service.refreshForCredential(null, DATE))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.refreshForCredential("  ", DATE))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void topicsCommandRejectsEmptyEnabledWatchesAndLanguageScope() {
    when(watchSync.listEnabledByRepository(REPOSITORY_ID, false)).thenReturn(List.of());
    assertThatThrownBy(() -> service.topicsCommand(REPOSITORY_ID, "language", DATE))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("No enabled topic watches");
  }

  @Test
  void starsRepairSkipsQueriesThatDoNotNeedRefill() {
    CollectionRequestService starsService =
        new CollectionRequestService(
            requests,
            tx,
            settings,
            catalog,
            searchQueries,
            watchSync,
            growthEvents,
            json,
            new CollectorSearchSettings("stars", "desc"),
            creation,
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));
    when(requests.activeRequest(REPOSITORY_ID))
        .thenReturn(List.of(new ActiveRequestScheduleRow(77L, DATE)));
    LocalDate tip = DATE.minusDays(1);
    when(requests.incompatibleSearchTipDates(REPOSITORY_ID, DATE.minusDays(14), DATE))
        .thenReturn(List.of(tip));
    SearchQuery disabled =
        new SearchQuery(
            12L, REPOSITORY_ID, "q", "stars:>1", false, 30, Instant.EPOCH, Instant.EPOCH);
    SearchQuery enabled =
        new SearchQuery(
            13L, REPOSITORY_ID, "q2", "stars:>2", true, 30, Instant.EPOCH, Instant.EPOCH);
    when(searchQueries.listByRepository(REPOSITORY_ID)).thenReturn(List.of(disabled, enabled));
    when(requests.needsStarsRepair(13L, tip)).thenReturn(false);
    stubRepositoryCreate();

    starsService.manual(REPOSITORY_ID, DATE);

    verify(requests, never())
        .insertTask(
            any(),
            eq(77L),
            eq(REPOSITORY_ID),
            eq(TaskType.SEARCH_QUERY.name()),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void onTrackingEnabledCreatesManualCollectionWork() {
    stubRepositoryCreate();
    service.onTrackingEnabled(REPOSITORY_ID, DATE);
    verify(requests)
        .insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE));
  }

  @Test
  void existingCredentialDiscoveryWithDiscoverTasksDoesNotAppend() {
    UUID publicId = UUID.randomUUID();
    when(requests.activeCredentialDiscovery("owner-7"))
        .thenReturn(List.of(new ActiveCollectionRequestRef(66L, publicId)));
    when(requests.countDiscoverTasks(66L)).thenReturn(2L);
    when(requests.taskPublicIds(66L)).thenReturn(List.of(publicId));

    Created created = service.refreshForCredential("owner-7", DATE);

    assertThat(created.coalesced()).isTrue();
    verify(requests, never())
        .insertDiscoverTask(
            any(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any(),
            any(),
            anyString());
  }

  @Test
  void targetIdParsesDatedSearchKeys() {
    assertThat(CollectionRequestService.targetId("query:12@2026-06-01")).isEqualTo(12L);
    assertThat(CollectionRequestService.searchTargetKey(12L, DATE, DATE.plusDays(1)))
        .isEqualTo("query:12@" + DATE);
  }

  private void stubRepositoryCreate() {
    when(requests.repositoryWithOwner(REPOSITORY_ID))
        .thenReturn(Optional.of(new RepositoryWithOwner(REPOSITORY_ID, 202L, "repo", "owner")));
    when(requests.existingRequest(eq(REPOSITORY_ID), any())).thenReturn(Optional.empty());
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(99L);
    when(requests.insertTask(
            any(),
            anyLong(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(100L);
    when(requests.taskPublicIds(99L)).thenReturn(List.of(UUID.randomUUID()));
  }

  private void stubCredentialDiscoveryInsert() {
    when(requests.activeCredentialDiscovery(anyString())).thenReturn(List.of());
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(6L);
    when(requests.insertCredentialRequest(any(), eq(DATE), anyString())).thenReturn(44L);
    when(requests.insertDiscoverTask(
            any(),
            eq(44L),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any(),
            any(),
            anyString()))
        .thenReturn(45L);
    when(requests.taskPublicIds(44L)).thenReturn(List.of(UUID.randomUUID()));
  }

  private static JobRequest parentEnvelope() {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.STATS,
        new RepositoryTarget("202", "owner", "repo"),
        DATE,
        1,
        Parameters.repository(),
        "rgm-results",
        Instant.parse("2026-06-01T12:00:00Z"),
        AUTH);
  }

  private static Repository repository(long id, long ownerId) {
    return new Repository(
        id,
        900L + id,
        ownerId,
        "repo",
        "owner/repo",
        null,
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        0,
        0,
        0,
        0,
        0,
        true,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        null,
        null,
        null,
        Instant.EPOCH,
        Instant.EPOCH);
  }

  private static OrchestrationSettings orchestrationSettings() {
    return new OrchestrationSettings(
        true,
        "default",
        "rgm-results",
        Duration.ofHours(1),
        Duration.ofSeconds(30),
        Duration.ofSeconds(5),
        Duration.ofSeconds(2),
        Duration.ofSeconds(5),
        true,
        List.of(
            new OrchestrationSettings.Node(
                "node-a",
                "default",
                URI.create("http://collector-a"),
                true,
                "service-token-01234567890123456789")),
        List.of());
  }
}
