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
import com.kholodilin.repogrowth.collection.model.CollectionTaskSpec;
import com.kholodilin.repogrowth.collection.model.ExistingCollectionRequest;
import com.kholodilin.repogrowth.collection.model.LatestCollectionTask;
import com.kholodilin.repogrowth.collection.model.OpenCollectionTask;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.RepositoryWithOwner;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import com.kholodilin.repogrowth.collection.service.CollectionRequestService.Created;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.CollectorSearchSettings;
import com.kholodilin.repogrowth.common.model.PriorTrackedRank;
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
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CollectionRequestCreationTest {
  private final CollectionCredentialGate credentialGate = mock(CollectionCredentialGate.class);

  private static final LocalDate DATE = LocalDate.parse("2026-06-01");
  private static final long REPOSITORY_ID = 42L;
  private static final AuthorizationScope AUTH =
      new AuthorizationScope(UUID.randomUUID().toString(), "github-main");

  private CollectionRequests requests;
  private SearchCollectionSupport searchQueries;
  private TopicWatchSync watchSync;
  private GrowthEventApply growthEvents;
  private JsonMapper json;
  private CollectionRequestCreation creation;

  @BeforeEach
  void setUp() {
    requests = mock(CollectionRequests.class);
    searchQueries = mock(SearchCollectionSupport.class);
    watchSync = mock(TopicWatchSync.class);
    when(searchQueries.priorSuccessfulRank(anyLong(), anyLong()))
        .thenReturn(PriorTrackedRank.none());
    when(watchSync.priorSuccessfulRank(anyLong())).thenReturn(PriorTrackedRank.none());
    growthEvents = mock(GrowthEventApply.class);
    json = JsonMapper.builder().build();
    OrchestrationSettings settings =
        new OrchestrationSettings(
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
    when(searchQueries.listByRepository(anyLong())).thenReturn(List.of());
    when(watchSync.listByRepository(anyLong())).thenReturn(List.of());
    when(growthEvents.ensureDefaults(REPOSITORY_ID))
        .thenReturn(
            List.of(
                new GrowthEventSetting(
                    REPOSITORY_ID, "RELEASE", true, Instant.EPOCH, Instant.EPOCH)));
    when(credentialGate.nodeEligible(anyString())).thenReturn(true);
    when(credentialGate.vaultAvailable()).thenReturn(true);
    when(credentialGate.scope(anyLong())).thenReturn(AUTH);
    when(credentialGate.discoveryScope(anyString())).thenReturn(AUTH);
    when(requests.latestTask(anyLong(), anyString(), anyString())).thenReturn(Optional.empty());
    when(requests.hasLiveInFlightWork(anyLong())).thenReturn(true);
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
  }

  @Test
  void createInsertsNewRepositoryWorkWhenNoneExists() {
    stubRepository();
    when(requests.existingRequest(REPOSITORY_ID, "manual")).thenReturn(Optional.empty());
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(
            any(), eq(REPOSITORY_ID), anyString(), anyString(), eq(DATE)))
        .thenReturn(99L);
    when(requests.insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(100L);
    UUID requestId = UUID.randomUUID();
    when(requests.taskPublicIds(99L)).thenReturn(List.of(requestId));

    Created created = creation.create(REPOSITORY_ID, DATE, "manual", false, null, null);

    assertThat(created.coalesced()).isFalse();
    verify(requests).advisoryLock(REPOSITORY_ID);
    verify(watchSync).sync(REPOSITORY_ID);
    verify(requests, atLeastOnce())
        .insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
    verify(requests, atLeastOnce()).insertAttempt(any(), anyLong(), eq(7L));
    verify(requests, atLeastOnce()).insertDispatch(any(), anyString(), anyString(), any());
  }

  @Test
  void expiredActiveDoesNotAbsorbCollect() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    UUID staleAttempt = UUID.randomUUID();
    ExistingCollectionRequest existing = existingRow(99L, publicId, DATE, "manual", "ACTIVE");
    when(requests.existingRequest(REPOSITORY_ID, "manual")).thenReturn(Optional.of(existing));
    when(requests.hasLiveInFlightWork(99L)).thenReturn(false);
    when(requests.openTasksForRequest(99L))
        .thenReturn(List.of(new OpenCollectionTask(5L, staleAttempt)));
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(
            any(), eq(REPOSITORY_ID), anyString(), anyString(), eq(DATE)))
        .thenReturn(100L);
    when(requests.insertTask(
            any(),
            eq(100L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(101L);
    when(requests.taskPublicIds(100L)).thenReturn(List.of(UUID.randomUUID()));

    Created created = creation.create(REPOSITORY_ID, DATE, "manual", false, null, null);

    assertThat(created.coalesced()).isFalse();
    verify(requests).cancelAttempt(staleAttempt);
    verify(requests).blockDispatch(staleAttempt, OrchestrationStates.LAST_ERROR_DEADLINE);
    verify(requests).cancelTask(5L);
    verify(requests).forceCancelRequest(99L);
    verify(requests)
        .insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), eq("manual"), eq(DATE));
  }

  @Test
  void healthyActiveStillCoalescesCollect() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    ExistingCollectionRequest existing = existingRow(99L, publicId, DATE, "manual", "ACTIVE");
    when(requests.existingRequest(REPOSITORY_ID, "manual")).thenReturn(Optional.of(existing));
    when(requests.hasLiveInFlightWork(99L)).thenReturn(true);
    when(requests.lockRequestState(99L)).thenReturn("ACTIVE");
    when(requests.taskPublicIds(99L)).thenReturn(List.of(publicId));
    stubAppendChain();

    Created created = creation.create(REPOSITORY_ID, DATE, "manual", false, null, null);

    assertThat(created.coalesced()).isTrue();
    verify(requests, never()).forceCancelRequest(anyLong());
    verify(requests, never()).insertRepositoryRequest(any(), anyLong(), anyString(), any(), any());
  }

  @Test
  void createCoalescesOntoAnActiveRequestAndAppendsDefaultTasks() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    ExistingCollectionRequest existing = existingRow(99L, publicId, DATE, "manual", "ACTIVE");
    when(requests.existingRequest(REPOSITORY_ID, "manual")).thenReturn(Optional.of(existing));
    when(requests.lockRequestState(99L)).thenReturn("ACTIVE");
    when(requests.taskPublicIds(99L)).thenReturn(List.of(publicId));
    stubAppendChain();

    Created created = creation.create(REPOSITORY_ID, DATE, "manual", false, null, null);

    assertThat(created.coalesced()).isTrue();
    assertThat(created.requestId()).isEqualTo(publicId);
    verify(requests, times(6)).latestTask(eq(99L), anyString(), eq("repository"));
    verify(requests, times(6))
        .insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void nextDayLeavesQueuedWorkOnTheLiveRequest() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    ExistingCollectionRequest existing = existingRow(99L, publicId, DATE, "manual", "ACTIVE");
    when(requests.existingRequest(REPOSITORY_ID, "manual")).thenReturn(Optional.of(existing));
    when(requests.hasLiveInFlightWork(99L)).thenReturn(true);
    when(requests.lockRequestState(99L)).thenReturn("ACTIVE");
    when(requests.latestTask(anyLong(), anyString(), anyString()))
        .thenReturn(Optional.of(new LatestCollectionTask(5L, "ACCEPTED", UUID.randomUUID(), null)));
    when(requests.taskPublicIds(99L)).thenReturn(List.of(publicId));

    Created created = creation.create(REPOSITORY_ID, DATE.plusDays(1), "manual", false, null, null);

    assertThat(created.coalesced()).isTrue();
    assertThat(created.requestId()).isEqualTo(publicId);
    verify(requests, never()).cancelTask(anyLong());
    verify(requests, never()).forceCancelRequest(anyLong());
    verify(requests, never())
        .insertTask(
            any(),
            anyLong(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void nextDaySupersedesAnIdleRequest() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    ExistingCollectionRequest existing = existingRow(99L, publicId, DATE, "manual", "ACTIVE");
    when(requests.existingRequest(REPOSITORY_ID, "manual")).thenReturn(Optional.of(existing));
    when(requests.hasLiveInFlightWork(99L)).thenReturn(false);
    when(requests.lockRequestState(99L)).thenReturn("ACTIVE");
    when(requests.openTasksForRequest(99L)).thenReturn(List.of());
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(
            any(), eq(REPOSITORY_ID), anyString(), anyString(), eq(DATE.plusDays(1))))
        .thenReturn(100L);
    when(requests.insertTask(
            any(),
            eq(100L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(101L);
    when(requests.taskPublicIds(100L)).thenReturn(List.of(UUID.randomUUID()));

    Created created = creation.create(REPOSITORY_ID, DATE.plusDays(1), "manual", false, null, null);

    assertThat(created.coalesced()).isFalse();
    verify(requests).forceCancelRequest(99L);
    verify(requests, never()).cancelTask(anyLong());
  }

  @Test
  void createDoesNotCoalesceOntoExpiredActiveShell() {
    stubRepository();
    UUID stalePublicId = UUID.randomUUID();
    ExistingCollectionRequest expired = existingRow(99L, stalePublicId, DATE, "manual", "ACTIVE");
    when(requests.existingRequest(REPOSITORY_ID, "manual"))
        .thenReturn(Optional.of(expired))
        .thenReturn(Optional.empty());
    when(requests.hasLiveInFlightWork(99L)).thenReturn(false);
    when(requests.openTasksForRequest(99L))
        .thenReturn(List.of(new OpenCollectionTask(11L, UUID.randomUUID())));
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(81L);
    when(requests.insertTask(
            any(),
            eq(81L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(1L);
    when(requests.taskPublicIds(81L)).thenReturn(List.of(UUID.randomUUID()));
    stubAppendChain();

    Created created = creation.create(REPOSITORY_ID, DATE, "manual", false, null, null);

    assertThat(created.coalesced()).isFalse();
    verify(requests).forceCancelRequest(99L);
    verify(requests)
        .insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE));
  }

  @Test
  void refreshWithoutCredentialFailsClosed() {
    stubRepository();
    when(requests.existingRequest(REPOSITORY_ID, null)).thenReturn(Optional.empty());
    when(credentialGate.scope(anyLong())).thenReturn(null);
    when(credentialGate.vaultAvailable()).thenReturn(false);
    creation =
        new CollectionRequestCreation(
            requests,
            creationSettings(),
            searchQueries,
            watchSync,
            growthEvents,
            json,
            new CollectorSearchSettings("best_match", "desc"),
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));

    assertThatThrownBy(() -> creation.create(REPOSITORY_ID, DATE, null, true, null, null))
        .isInstanceOf(ApiException.class)
        .hasMessage("Configure a credential before refreshing repositories");
  }

  @Test
  void missingRepositoryReturnsNotFound() {
    when(requests.repositoryWithOwner(REPOSITORY_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> creation.create(REPOSITORY_ID, DATE, null, false, null, null))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Repository not found");
  }

  @Test
  void ensureCollectorNodeRejectsPoolsWithoutEnabledNodes() {
    var strict =
        new CollectionRequestCreation(
            requests,
            new OrchestrationSettings(
                true,
                "default",
                "rgm-results",
                Duration.ofHours(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true,
                List.of(),
                List.of()),
            searchQueries,
            watchSync,
            growthEvents,
            json,
            new CollectorSearchSettings("best_match", "desc"),
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));

    assertThatThrownBy(() -> strict.ensureCollectorNode("default", "202"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("No collector is configured");

    when(credentialGate.nodeEligible("node-a")).thenReturn(false);
    var filtered =
        new CollectionRequestCreation(
            requests,
            new OrchestrationSettings(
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
                        "node-off",
                        "default",
                        URI.create("http://collector-off"),
                        false,
                        "service-token-01234567890123456789"),
                    new OrchestrationSettings.Node(
                        "node-other",
                        "other",
                        URI.create("http://collector-other"),
                        true,
                        "service-token-01234567890123456789"),
                    new OrchestrationSettings.Node(
                        "node-a",
                        "default",
                        URI.create("http://collector-a"),
                        true,
                        "service-token-01234567890123456789")),
                List.of()),
            searchQueries,
            watchSync,
            growthEvents,
            json,
            new CollectorSearchSettings("best_match", "desc"),
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));
    assertThatThrownBy(() -> filtered.ensureCollectorNode("default", "202"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("No collector is configured");
  }

  @Test
  void appendRequeuesFailedTasksWithTheCurrentBinding() {
    UUID stale = UUID.randomUUID();
    when(requests.latestTask(99L, TaskType.STATS.name(), "repository"))
        .thenReturn(Optional.of(new LatestCollectionTask(3L, "FAILED", stale, stale)));
    stubAppendChain();
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE),
        DATE);
    verify(requests)
        .insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            eq(TaskType.STATS.name()),
            eq("repository"),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void appendCancelsOpenTasksWhoseBindingNoLongerMatches() {
    UUID staleAttempt = UUID.randomUUID();
    UUID staleContext = UUID.randomUUID();
    when(requests.latestTask(99L, TaskType.TRAFFIC.name(), "repository"))
        .thenReturn(
            Optional.of(new LatestCollectionTask(4L, "ACCEPTED", staleAttempt, staleContext)));
    stubAppendChain();
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.TRAFFIC, "repository", Parameters.repository(), DATE),
        DATE);
    verify(requests).cancelAttempt(staleAttempt);
    verify(requests).blockDispatch(staleAttempt, "STALE_BINDING");
    verify(requests).cancelTask(4L);
    verify(requests)
        .insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            eq(TaskType.TRAFFIC.name()),
            eq("repository"),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void appendSkipsOpenTasksWhenTheCurrentBindingStillMatches() {
    when(requests.latestTask(99L, TaskType.STATS.name(), "repository"))
        .thenReturn(
            Optional.of(
                new LatestCollectionTask(
                    1L, "ACCEPTED", UUID.randomUUID(), UUID.fromString(AUTH.context()))));
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE),
        DATE);
    verify(requests, never())
        .insertTask(
            any(),
            anyLong(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
    verify(requests, never()).cancelTask(anyLong());
  }

  @Test
  void appendCancelsOpenTasksWhoseStoredBindingIsMissing() {
    UUID staleAttempt = UUID.randomUUID();
    when(requests.latestTask(99L, TaskType.STATS.name(), "repository"))
        .thenReturn(Optional.of(new LatestCollectionTask(4L, "READY", staleAttempt, null)));
    stubAppendChain();
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE),
        DATE);
    verify(requests).cancelAttempt(staleAttempt);
    verify(requests).blockDispatch(staleAttempt, "STALE_BINDING");
    verify(requests).cancelTask(4L);
  }

  @Test
  void appendRequeuesOpenTasksWhenCurrentBindingIsMissing() {
    UUID staleAttempt = UUID.randomUUID();
    when(credentialGate.scope(REPOSITORY_ID)).thenReturn(null);
    when(requests.latestTask(99L, TaskType.STATS.name(), "repository"))
        .thenReturn(
            Optional.of(
                new LatestCollectionTask(
                    5L, "ACCEPTED", staleAttempt, UUID.fromString(AUTH.context()))));
    stubAppendChain();
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE),
        DATE);
    verify(requests).cancelAttempt(staleAttempt);
    verify(requests).cancelTask(5L);
  }

  @Test
  void appendSkipsOpenTasksWhenBothSidesHaveNoBinding() {
    when(credentialGate.scope(REPOSITORY_ID)).thenReturn(null);
    when(requests.latestTask(99L, TaskType.STATS.name(), "repository"))
        .thenReturn(Optional.of(new LatestCollectionTask(1L, "RUNNING", UUID.randomUUID(), null)));
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE),
        DATE);
    verify(requests, never())
        .insertTask(
            any(),
            anyLong(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void appendRequeuesCancelledTasks() {
    when(requests.latestTask(99L, TaskType.STATS.name(), "repository"))
        .thenReturn(
            Optional.of(
                new LatestCollectionTask(3L, "CANCELLED", UUID.randomUUID(), UUID.randomUUID())));
    stubAppendChain();
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE),
        DATE);
    verify(requests)
        .insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            eq(TaskType.STATS.name()),
            eq("repository"),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void appendSkipsDuplicateTaskKeys() {
    when(requests.latestTask(99L, TaskType.STATS.name(), "repository"))
        .thenReturn(
            Optional.of(
                new LatestCollectionTask(
                    1L, "SUCCEEDED", UUID.randomUUID(), UUID.fromString(AUTH.context()))));
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE),
        DATE);
    verify(requests, never())
        .insertTask(
            any(),
            anyLong(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void createRefreshBuildsDiscoverOnlyWork() {
    stubRepository();
    when(requests.existingRequest(REPOSITORY_ID, null)).thenReturn(Optional.empty());
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(101L);
    when(requests.insertTask(
            any(),
            eq(101L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(102L);
    when(requests.taskPublicIds(101L)).thenReturn(List.of(UUID.randomUUID()));

    Created created = creation.create(REPOSITORY_ID, DATE, null, true, null, null);

    assertThat(created.coalesced()).isFalse();
    verify(requests)
        .insertTask(
            any(),
            eq(101L),
            eq(REPOSITORY_ID),
            eq(TaskType.DISCOVER_REPOSITORIES.name()),
            eq("repository"),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void staleInactiveRequestIsIgnoredForCoalescing() {
    stubRepository();
    ExistingCollectionRequest stale =
        existingRow(80L, UUID.randomUUID(), DATE.minusDays(3), "scheduled:x", "COMPLETED");
    when(requests.existingRequest(REPOSITORY_ID, "manual")).thenReturn(Optional.of(stale));
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(
            any(), eq(REPOSITORY_ID), anyString(), anyString(), eq(DATE)))
        .thenReturn(81L);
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
        .thenReturn(82L);
    when(requests.taskPublicIds(81L)).thenReturn(List.of(UUID.randomUUID()));

    Created created = creation.create(REPOSITORY_ID, DATE, "manual", false, null, null);

    assertThat(created.coalesced()).isFalse();
    verify(requests)
        .insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), eq("manual"), eq(DATE));
  }

  @Test
  void refreshCoalesceEnqueuesDiscoverTaskOntoActiveRequest() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    when(requests.existingRequest(REPOSITORY_ID, null))
        .thenReturn(Optional.of(existingRow(99L, publicId, DATE, null, "ACTIVE")));
    when(requests.lockRequestState(99L)).thenReturn("ACTIVE");
    when(requests.countDiscoverTasks(99L)).thenReturn(0L);
    stubDiscoverAppendChain();
    when(requests.taskPublicIds(99L)).thenReturn(List.of(publicId));

    Created created = creation.create(REPOSITORY_ID, DATE, null, true, null, null);

    assertThat(created.coalesced()).isTrue();
    verify(requests)
        .insertDiscoverTaskWithRepository(
            any(), eq(99L), eq(REPOSITORY_ID), anyLong(), any(), any(), anyString());
    verify(requests).insertDispatch(any(), anyString(), anyString(), any());
  }

  @Test
  void refreshCoalesceRecreatesWhenTheLockedRequestIsNoLongerActive() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    when(requests.existingRequest(REPOSITORY_ID, null))
        .thenReturn(Optional.of(existingRow(99L, publicId, DATE, null, "ACTIVE")))
        .thenReturn(Optional.empty());
    when(requests.lockRequestState(99L)).thenReturn("SUCCEEDED");
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(81L);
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
        .thenReturn(82L);
    when(requests.taskPublicIds(81L)).thenReturn(List.of(UUID.randomUUID()));

    Created created = creation.create(REPOSITORY_ID, DATE, null, true, null, null);

    assertThat(created.coalesced()).isFalse();
    verify(requests)
        .insertTask(
            any(),
            eq(81L),
            eq(REPOSITORY_ID),
            eq(TaskType.DISCOVER_REPOSITORIES.name()),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void refreshCoalesceFailsClosedWhenDiscoverBindingDisappears() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    when(requests.existingRequest(REPOSITORY_ID, null))
        .thenReturn(Optional.of(existingRow(99L, publicId, DATE, null, "ACTIVE")));
    when(requests.lockRequestState(99L)).thenReturn("ACTIVE");
    when(requests.countDiscoverTasks(99L)).thenReturn(0L);
    stubDiscoverAppendChain();
    when(credentialGate.scope(REPOSITORY_ID)).thenReturn(null);

    assertThatThrownBy(() -> creation.create(REPOSITORY_ID, DATE, null, true, null, null))
        .isInstanceOf(ApiException.class)
        .hasMessage("Configure a credential before refreshing repositories");
  }

  @Test
  void attachRequestedRecreatesWhenRequestIsNoLongerActive() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    CollectionTaskSpec spec =
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE);
    when(requests.existingRequest(REPOSITORY_ID, null))
        .thenReturn(Optional.of(existingRow(60L, publicId, DATE, null, "ACTIVE")))
        .thenReturn(Optional.empty());
    when(requests.lockRequestState(60L)).thenReturn("FAILED");
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(61L);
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
        .thenReturn(62L);
    when(requests.taskPublicIds(61L)).thenReturn(List.of(UUID.randomUUID()));

    Created created = creation.create(REPOSITORY_ID, DATE, null, false, List.of(spec), null);

    assertThat(created.coalesced()).isFalse();
    verify(requests, times(2)).existingRequest(REPOSITORY_ID, null);
  }

  @Test
  void appendInsertsMissingTasksAndSetsAuthorization() {
    when(requests.latestTask(99L, TaskType.TRAFFIC.name(), "repository"))
        .thenReturn(Optional.empty());
    stubAppendChain();
    when(requests.insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(500L);

    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.TRAFFIC, "repository", Parameters.repository(), DATE),
        DATE);

    verify(requests).setTaskAuthorization(any(), eq("github-main"), eq(500L));
    verify(requests).insertDispatchForNode(any(), eq(7L), anyString(), any());
  }

  @Test
  void requeueActiveRepositorySkipsWhenNoActiveRequest() {
    when(requests.activeRequest(REPOSITORY_ID)).thenReturn(List.of());
    creation.requeueActiveRepository(REPOSITORY_ID);
    verify(requests).advisoryLock(REPOSITORY_ID);
    verify(requests, never()).lockRequest(anyLong());
  }

  @Test
  void requeueActiveRepositorySkipsWhenTheLockedRequestIsIdle() {
    when(requests.activeRequest(REPOSITORY_ID))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow(
                    99L, DATE)));
    when(requests.lockRequestState(99L)).thenReturn("SUCCEEDED");
    creation.requeueActiveRepository(REPOSITORY_ID);
    verify(requests).lockRequest(99L);
    verify(watchSync, never()).sync(REPOSITORY_ID);
  }

  @Test
  void requeueActiveRepositoryAppendsDefaultWorkOnTheActiveRequest() {
    when(requests.activeRequest(REPOSITORY_ID))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow(
                    99L, DATE)));
    when(requests.lockRequestState(99L)).thenReturn("ACTIVE");
    stubAppendChain();
    creation.requeueActiveRepository(REPOSITORY_ID);
    verify(watchSync).sync(REPOSITORY_ID);
    verify(requests, times(6))
        .insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void appendEmbedsGrowthEventSettingsForGrowthEventTasks() {
    when(requests.latestTask(99L, TaskType.GROWTH_EVENTS.name(), "repository"))
        .thenReturn(Optional.empty());
    stubAppendChain();
    creation.append(
        99L,
        REPOSITORY_ID,
        new CollectionTaskSpec(TaskType.GROWTH_EVENTS, "repository", Parameters.repository(), DATE),
        DATE);
    verify(growthEvents).ensureDefaults(REPOSITORY_ID);
    verify(requests)
        .insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            eq(TaskType.GROWTH_EVENTS.name()),
            eq("repository"),
            anyString(),
            contains("RELEASE"),
            anyLong(),
            any());
  }

  @Test
  void datedSpecRewritesSearchTargetKeysAcrossRequestDates() {
    Parameters parameters = new Parameters("stars:>1", null, null, 30, "stars", "desc", true);
    CollectionTaskSpec dated =
        creation.datedSpec(
            new CollectionTaskSpec(TaskType.SEARCH_QUERY, "query:12", parameters),
            DATE.minusDays(1),
            DATE);
    assertThat(dated.key()).isEqualTo("query:12@" + DATE.minusDays(1));
    assertThat(creation.datedSearchSpec(12L, parameters, DATE, DATE).key()).isEqualTo("query:12");
  }

  @Test
  void searchParametersFreezeConfiguredSortAndVisibility() {
    when(requests.searchPublic(12L)).thenReturn(false);
    SearchQuery query =
        new SearchQuery(
            12L, REPOSITORY_ID, "name", "stars:>1", true, 25, Instant.EPOCH, Instant.EPOCH);
    Parameters parameters = creation.searchParameters(query);
    assertThat(parameters.sort()).isNull();
    assertThat(parameters.publicOnly()).isFalse();
    creation =
        new CollectionRequestCreation(
            requests,
            creationSettings(),
            searchQueries,
            watchSync,
            growthEvents,
            json,
            new CollectorSearchSettings("stars", "desc"),
            credentialGate,
            java.time.Clock.fixed(
                java.time.Instant.parse("2026-06-01T12:00:00Z"), java.time.ZoneOffset.UTC));
    when(requests.searchPublic(12L)).thenReturn(true);
    parameters = creation.searchParameters(query);
    assertThat(parameters.sort()).isEqualTo("stars");
    assertThat(parameters.publicOnly()).isTrue();
  }

  @Test
  void recreateInactiveRequestAfterLockShowsNonActiveState() {
    stubRepository();
    UUID publicId = UUID.randomUUID();
    ExistingCollectionRequest active = existingRow(70L, publicId, DATE, null, "ACTIVE");
    when(requests.existingRequest(REPOSITORY_ID, null))
        .thenReturn(Optional.of(active))
        .thenReturn(Optional.empty());
    when(requests.lockRequestState(70L)).thenReturn("COMPLETED");
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(71L);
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
        .thenReturn(72L);
    when(requests.taskPublicIds(71L)).thenReturn(List.of(UUID.randomUUID()));

    Created created = creation.create(REPOSITORY_ID, DATE, null, false, null, null);

    assertThat(created.coalesced()).isFalse();
    verify(requests, times(2)).existingRequest(REPOSITORY_ID, null);
  }

  @Test
  void requestedSpecsBypassDefaultRepositoryTasks() {
    stubRepository();
    when(requests.existingRequest(REPOSITORY_ID, null)).thenReturn(Optional.empty());
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(90L);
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
        .thenReturn(91L);
    when(requests.taskPublicIds(90L)).thenReturn(List.of(UUID.randomUUID()));
    CollectionTaskSpec spec =
        new CollectionTaskSpec(TaskType.STATS, "repository", Parameters.repository(), DATE);

    creation.create(REPOSITORY_ID, DATE, null, false, List.of(spec), null);

    verify(requests, times(1))
        .insertTask(
            any(),
            eq(90L),
            eq(REPOSITORY_ID),
            eq(TaskType.STATS.name()),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void createIncludesEnabledSearchQueriesAndTopicWatches() {
    stubRepository();
    SearchQuery query =
        new SearchQuery(
            3L, REPOSITORY_ID, "name", "stars:>10", true, 20, Instant.EPOCH, Instant.EPOCH);
    when(searchQueries.listByRepository(REPOSITORY_ID)).thenReturn(List.of(query));
    TopicWatch watch =
        new TopicWatch(
            4L,
            REPOSITORY_ID,
            "java",
            "en",
            "stars",
            "desc",
            true,
            15,
            Instant.EPOCH,
            Instant.EPOCH);
    when(watchSync.listByRepository(REPOSITORY_ID)).thenReturn(List.of(watch));
    when(requests.searchPublic(3L)).thenReturn(true);
    when(requests.topicsPublic(REPOSITORY_ID)).thenReturn(false);
    when(requests.existingRequest(REPOSITORY_ID, null)).thenReturn(Optional.empty());
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(120L);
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
        .thenReturn(121L);
    when(requests.taskPublicIds(120L)).thenReturn(List.of(UUID.randomUUID()));

    creation.create(REPOSITORY_ID, DATE, null, false, null, null);

    verify(requests, atLeastOnce())
        .insertTask(
            any(),
            eq(120L),
            eq(REPOSITORY_ID),
            eq(TaskType.SEARCH_QUERY.name()),
            eq("query:3"),
            anyString(),
            anyString(),
            anyLong(),
            any());
    verify(requests, atLeastOnce())
        .insertTask(
            any(),
            eq(120L),
            eq(REPOSITORY_ID),
            eq(TaskType.TOPIC_WATCH.name()),
            eq("watch:4"),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void createSkipsDisabledSearchQueriesAndTopicWatches() {
    stubRepository();
    SearchQuery disabledQuery =
        new SearchQuery(
            8L, REPOSITORY_ID, "name", "stars:>10", false, 20, Instant.EPOCH, Instant.EPOCH);
    when(searchQueries.listByRepository(REPOSITORY_ID)).thenReturn(List.of(disabledQuery));
    TopicWatch disabledWatch =
        new TopicWatch(
            9L,
            REPOSITORY_ID,
            "java",
            "en",
            "stars",
            "desc",
            false,
            15,
            Instant.EPOCH,
            Instant.EPOCH);
    when(watchSync.listByRepository(REPOSITORY_ID)).thenReturn(List.of(disabledWatch));
    when(requests.existingRequest(REPOSITORY_ID, null)).thenReturn(Optional.empty());
    when(requests.upsertCollectorNode(anyString(), anyString(), anyString())).thenReturn(7L);
    when(requests.insertRepositoryRequest(any(), eq(REPOSITORY_ID), anyString(), any(), eq(DATE)))
        .thenReturn(130L);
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
        .thenReturn(131L);
    when(requests.taskPublicIds(130L)).thenReturn(List.of(UUID.randomUUID()));

    creation.create(REPOSITORY_ID, DATE, null, false, null, null);

    verify(requests, never())
        .insertTask(
            any(),
            eq(130L),
            eq(REPOSITORY_ID),
            eq(TaskType.SEARCH_QUERY.name()),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
    verify(requests, never())
        .insertTask(
            any(),
            eq(130L),
            eq(REPOSITORY_ID),
            eq(TaskType.TOPIC_WATCH.name()),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any());
  }

  @Test
  void topicsPublicAndSearchPublicDelegateToRepository() {
    when(requests.topicsPublic(REPOSITORY_ID)).thenReturn(true);
    when(requests.searchPublic(13L)).thenReturn(false);
    assertThat(creation.topicsPublic(REPOSITORY_ID)).isTrue();
    assertThat(creation.searchPublic(13L)).isFalse();
  }

  @Test
  void revisionIsStableForTheSameSnapshot() {
    String input = "STATS:repository:{\"repository\":{\"owner\":\"a\"}}";
    assertThat(CollectionRequestCreation.revision(input))
        .isEqualTo(CollectionRequestCreation.revision(input));
    assertThat(CollectionRequestCreation.revision(input))
        .isNotEqualTo(CollectionRequestCreation.revision(input + " "));
  }

  private OrchestrationSettings creationSettings() {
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

  private void stubRepository() {
    when(requests.repositoryWithOwner(REPOSITORY_ID))
        .thenReturn(Optional.of(new RepositoryWithOwner(REPOSITORY_ID, 202L, "repo", "owner")));
  }

  private static ExistingCollectionRequest existingRow(
      long id, UUID publicId, LocalDate date, String triggerKey, String state) {
    return new ExistingCollectionRequest(id, publicId, date, state, triggerKey);
  }

  private void stubDiscoverAppendChain() {
    UUID attempt = UUID.randomUUID();
    JobRequest parent =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            attempt,
            TaskType.STATS,
            new RepositoryTarget("202", "owner", "repo"),
            DATE,
            1,
            Parameters.repository(),
            "rgm-results",
            Instant.parse("2026-06-01T14:00:00Z"),
            AUTH);
    when(requests.firstDispatchPayload(99L)).thenReturn(json.writeValueAsString(parent));
    when(requests.nodeIdForAttempt(attempt)).thenReturn(7L);
    when(requests.nodeEndpoint(7L)).thenReturn("http://collector-a");
    when(requests.insertDiscoverTaskWithRepository(
            any(), eq(99L), eq(REPOSITORY_ID), anyLong(), any(), any(), anyString()))
        .thenReturn(250L);
  }

  private void stubAppendChain() {
    UUID attempt = UUID.randomUUID();
    JobRequest parent =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            attempt,
            TaskType.STATS,
            new RepositoryTarget("202", "owner", "repo"),
            DATE,
            1,
            Parameters.repository(),
            "rgm-results",
            Instant.parse("2026-06-01T14:00:00Z"),
            AUTH);
    when(requests.firstDispatchPayload(99L)).thenReturn(json.writeValueAsString(parent));
    when(requests.nodeIdForAttempt(attempt)).thenReturn(7L);
    when(requests.insertTask(
            any(),
            eq(99L),
            eq(REPOSITORY_ID),
            anyString(),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any()))
        .thenReturn(200L);
  }
}
