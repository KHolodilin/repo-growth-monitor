package com.kholodilin.repogrowth.collection.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.collector.contracts.CollectorHttpHeaders;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.service.CollectionRequestService;
import com.kholodilin.repogrowth.collection.service.IdempotentCollectionRequests;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.identity.security.ResourceAccessPolicy;
import com.kholodilin.repogrowth.search.model.SearchQuery;
import com.kholodilin.repogrowth.search.service.SearchQueryService;
import com.kholodilin.repogrowth.topics.model.TopicWatch;
import com.kholodilin.repogrowth.topics.service.TopicVisibilityService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

class CollectionResourceControllerTest {

  private static final long NORTHSTAR_OWNER_ID = 10L;
  private static final long QUASAR_OWNER_ID = 11L;
  private static final long ATLAS_OWNER_ID = 99L;
  private static final long NORTHSTAR_REPO_ID = 101L;
  private static final long QUASAR_REPO_ID = 102L;
  private static final long ATLAS_REPO_ID = 199L;

  private ResourceAccessPolicy access;
  private OwnerAccessPolicy ownerAccess;
  private RepositoryService repositories;
  private IdempotentCollectionRequests idempotent;
  private PlanningWindow window;
  private SearchQueryService searchQueries;
  private TopicVisibilityService topicWatches;
  private CollectionRequestService commands;
  private CollectionResourceController controller;
  private MockMvc mvc;
  private Authentication adminAuth;
  private AppUser adminUser;

  @BeforeEach
  void setUp() {
    access = mock(ResourceAccessPolicy.class);
    ownerAccess = mock(OwnerAccessPolicy.class);
    repositories = mock(RepositoryService.class);
    idempotent = mock(IdempotentCollectionRequests.class);
    window = mock(PlanningWindow.class);
    searchQueries = mock(SearchQueryService.class);
    topicWatches = mock(TopicVisibilityService.class);
    commands = mock(CollectionRequestService.class);
    controller =
        new CollectionResourceController(
            access, ownerAccess, repositories, idempotent, window, searchQueries, topicWatches);
    ReflectionTestUtils.setField(controller, "commands", commands);
    when(window.businessDate()).thenReturn(LocalDate.of(2026, 11, 10));
    Instant now = Instant.parse("2026-11-10T06:00:00Z");
    adminUser =
        new AppUser(42L, "mock", "admin", "Admin", true, now, now, now, List.of(AppRole.ADMIN));
    AppUserPrincipal principal = new AppUserPrincipal(42L, "admin");
    adminAuth = new UsernamePasswordAuthenticationToken(principal, null, List.of());
    mvc = standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
  }

  @Test
  void repositoryCollectionRequiresIdempotencyKeyAndAdmin() throws Exception {
    stubMutateAllowed(13L);
    when(repositories.get(13L)).thenReturn(repo(13L, NORTHSTAR_OWNER_ID, "northstar/pulse"));
    when(ownerAccess.requireAdmin(isA(Authentication.class), eq(NORTHSTAR_OWNER_ID)))
        .thenReturn(adminUser);
    UUID requestId = UUID.randomUUID();
    when(idempotent.create(anyLong(), any(), anyLong(), any()))
        .thenReturn(
            new CollectionRequestService.Created(requestId, List.of(UUID.randomUUID()), false));

    mvc.perform(
            post("/api/v1/repositories/13/collections")
                .principal(adminAuth)
                .header(CollectorHttpHeaders.IDEMPOTENCY_KEY, "key-1")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.coalesced").value(false));
  }

  @Test
  void collectEnqueuesOnlyManageableOwnersNeverForeignSeededOwners() throws Exception {
    stubMutateAllowed(NORTHSTAR_REPO_ID);
    stubMutateAllowed(QUASAR_REPO_ID);
    stubMutateAllowed(ATLAS_REPO_ID);
    when(repositories.get(NORTHSTAR_REPO_ID))
        .thenReturn(repo(NORTHSTAR_REPO_ID, NORTHSTAR_OWNER_ID, "northstar/pulse"));
    when(repositories.get(QUASAR_REPO_ID))
        .thenReturn(repo(QUASAR_REPO_ID, QUASAR_OWNER_ID, "quasar/beacon"));
    when(repositories.get(ATLAS_REPO_ID))
        .thenReturn(repo(ATLAS_REPO_ID, ATLAS_OWNER_ID, "atlas/seed-fixture"));
    when(ownerAccess.requireAdmin(isA(Authentication.class), eq(NORTHSTAR_OWNER_ID)))
        .thenReturn(adminUser);
    when(ownerAccess.requireAdmin(isA(Authentication.class), eq(QUASAR_OWNER_ID)))
        .thenReturn(adminUser);
    when(ownerAccess.requireAdmin(isA(Authentication.class), eq(ATLAS_OWNER_ID)))
        .thenThrow(ApiException.notFound("Owner not found"));
    when(idempotent.create(anyLong(), any(), anyLong(), any()))
        .thenAnswer(invocation ->
            new CollectionRequestService.Created(
                UUID.randomUUID(), List.of(UUID.randomUUID()), false));

    mvc.perform(
            post("/api/v1/repositories/" + NORTHSTAR_REPO_ID + "/collections")
                .principal(adminAuth)
                .header(CollectorHttpHeaders.IDEMPOTENCY_KEY, "northstar-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isCreated());
    mvc.perform(
            post("/api/v1/repositories/" + QUASAR_REPO_ID + "/collections")
                .principal(adminAuth)
                .header(CollectorHttpHeaders.IDEMPOTENCY_KEY, "quasar-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isCreated());
    mvc.perform(
            post("/api/v1/repositories/" + ATLAS_REPO_ID + "/collections")
                .principal(adminAuth)
                .header(CollectorHttpHeaders.IDEMPOTENCY_KEY, "atlas-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    verify(idempotent)
        .create(
            eq(42L), eq("northstar-key"), eq(NORTHSTAR_REPO_ID), eq(LocalDate.of(2026, 11, 10)));
    verify(idempotent)
        .create(eq(42L), eq("quasar-key"), eq(QUASAR_REPO_ID), eq(LocalDate.of(2026, 11, 10)));
    verify(idempotent, never()).create(anyLong(), eq("atlas-key"), eq(ATLAS_REPO_ID), any());
    verify(idempotent, never()).create(anyLong(), any(), eq(ATLAS_REPO_ID), any());
  }

  @Test
  void runCommandsReturnCreatedPayloadAndUnavailableWithoutOrchestration() throws Exception {
    Instant now = Instant.parse("2026-11-10T06:00:00Z");
    SearchQuery query = new SearchQuery(5L, 13L, "outbox", "q", true, 50, now, now);
    TopicWatch watch = new TopicWatch(7L, 13L, "outbox", null, "stars", "desc", true, 50, now, now);
    doNothing()
        .when(access)
        .requireAction(
            eq(13L),
            eq(ResourceAccessPolicy.ResourceAction.MUTATE),
            eq(PublicationService.Module.DASHBOARD));
    doNothing()
        .when(access)
        .requireAction(
            eq(13L),
            eq(ResourceAccessPolicy.ResourceAction.MUTATE),
            eq(PublicationService.Module.TOPICS));
    when(searchQueries.getQuery(5L)).thenReturn(query);
    when(topicWatches.getWatch(7L)).thenReturn(watch);
    var created =
        new CollectionRequestService.Created(UUID.randomUUID(), List.of(UUID.randomUUID()), false);
    when(commands.searchCommand(anyLong(), any())).thenReturn(created);
    when(commands.searchAllCommand(anyLong(), any())).thenReturn(created);
    when(commands.topicCommand(anyLong(), any())).thenReturn(created);
    when(commands.topicsCommand(anyLong(), any(), any())).thenReturn(created);

    mvc.perform(post("/api/v1/search-queries/5/run"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.coalesced").value(false));
    mvc.perform(post("/api/v1/repositories/13/search-queries/run"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.coalesced").value(false));
    mvc.perform(post("/api/v1/topic-watches/7/run"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.coalesced").value(false));
    mvc.perform(post("/api/v1/repositories/13/topic-watches/run").param("scope", "language"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.coalesced").value(false));

    when(topicWatches.getWatch(9L)).thenThrow(ApiException.notFound("Topic watch not found"));
    mvc.perform(post("/api/v1/topic-watches/9/run"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    ReflectionTestUtils.setField(controller, "commands", null);
    mvc.perform(post("/api/v1/search-queries/5/run"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
  }

  private void stubMutateAllowed(long repositoryId) {
    doNothing()
        .when(access)
        .requireAction(
            eq(repositoryId),
            eq(ResourceAccessPolicy.ResourceAction.MUTATE),
            eq(PublicationService.Module.DASHBOARD));
  }

  private static Repository repo(long id, long ownerId, String fullName) {
    Instant now = Instant.parse("2026-11-10T06:00:00Z");
    String name = fullName.substring(fullName.indexOf('/') + 1);
    return new Repository(
        id, id * 10, ownerId, name, fullName, "d", "PUBLIC", "main", "Java", false, false, 1, 0, 0,
        0, 0, true, now, now, now, now, null, null, now, now);
  }
}
