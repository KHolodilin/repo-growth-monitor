package com.kholodilin.repogrowth.administration.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.administration.service.OperatorAccess;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.HealthCheckItem;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositoryHealthResponse;
import com.kholodilin.repogrowth.catalog.model.RepositorySignals;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.GitHubException;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.support.WebMvcTestSecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = RepositoryController.class)
@Import(WebMvcTestSecurityConfig.class)
class RepositoryAdminWebMvcTest {

  @Autowired MockMvc mockMvc;
  @MockitoBean RepositoryService repositoryService;
  @MockitoBean PublicationService publicationService;
  @MockitoBean CurrentUserAccess currentUserAccess;
  @MockitoBean RepositoryHealthService repositoryHealthService;
  @MockitoBean ActivityClassifier activityClassifier;
  @MockitoBean OperatorAccess operatorAccess;

  private Repository repository;

  @BeforeEach
  void stubs() {
    Instant now = Instant.parse("2026-09-23T06:00:00Z");
    repository =
        new Repository(
            13L,
            99L,
            1L,
            "outbox",
            "acme/outbox",
            "desc",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            21,
            0,
            16,
            1,
            7,
            true,
            now,
            now,
            now,
            now,
            null,
            null,
            now,
            now);
    when(currentUserAccess.canSeePrivateRepositories()).thenReturn(true);
    when(operatorAccess.canSeePrivateRepositories()).thenReturn(true);
    when(operatorAccess.assignedOwnerIds()).thenReturn(Set.of(1L));
    org.mockito.Mockito.doNothing().when(operatorAccess).requireOwnerAdmin(1L);
    when(repositoryService.list(false)).thenReturn(List.of(repository));
    when(repositoryService.list(true)).thenReturn(List.of(repository));
    when(repositoryService.get(13L)).thenReturn(repository);
    when(repositoryService.setTracking(13L, true)).thenReturn(repository);
    when(repositoryService.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "acme", OwnerType.USER, null, "https://github.com/acme", now, now));
    when(repositoryService.topics(13L)).thenReturn(List.of("kafka"));
    when(repositoryHealthService.forRepository(any()))
        .thenReturn(
            new RepositoryHealthResponse(
                List.of(new HealthCheckItem("Description", true)), List.of()));
    when(activityClassifier.classify(anyBoolean(), any())).thenReturn(ActivityStatus.ACTIVE);
    when(repositoryService.signalsFor(any()))
        .thenReturn(Map.of(13L, new RepositorySignals(true, false)));
  }

  @Test
  void repositoryEndpointsReturnIdsAndSignals() throws Exception {
    mockMvc
        .perform(get("/api/v1/admin/repositories"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(13))
        .andExpect(jsonPath("$[0].fullName").value("acme/outbox"))
        .andExpect(jsonPath("$[0].watchers").value(0));
    mockMvc
        .perform(get("/api/v1/admin/repositories/13"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(13))
        .andExpect(jsonPath("$.accessible").value(true))
        .andExpect(jsonPath("$.watchers").value(0));
    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/tracking")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(13))
        .andExpect(jsonPath("$.watchers").value(0));
    verify(repositoryService).setTracking(13L, true);

    Repository unknownWatchers = withWatchers(repository, null);
    when(repositoryService.list(false)).thenReturn(List.of(unknownWatchers));
    when(repositoryService.get(13L)).thenReturn(unknownWatchers);
    when(repositoryService.setTracking(13L, true)).thenReturn(unknownWatchers);
    mockMvc
        .perform(get("/api/v1/admin/repositories"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(13))
        .andExpect(jsonPath("$[0].stars").value(21))
        .andExpect(jsonPath("$[0].watchers").doesNotExist());
    mockMvc
        .perform(get("/api/v1/admin/repositories/13"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.watchers").doesNotExist());
    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/tracking")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.watchers").doesNotExist());

    when(repositoryService.signalsFor(any()))
        .thenReturn(Map.of(13L, new RepositorySignals(false, true)));
    mockMvc
        .perform(get("/api/v1/admin/repositories/13"))
        .andExpect(jsonPath("$.accessible").value(false))
        .andExpect(jsonPath("$.trafficPermissionMissing").value(true));
  }

  @Test
  void mapsApiAndGitHubErrors() throws Exception {
    when(repositoryService.get(8L)).thenThrow(ApiException.notFound("missing"));
    mockMvc
        .perform(get("/api/v1/admin/repositories/8"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    doThrow(GitHubException.auth(401, "bad token")).when(repositoryService).list(false);
    mockMvc
        .perform(get("/api/v1/admin/repositories?refresh=false"))
        .andExpect(status().isUnauthorized());
    doThrow(GitHubException.rateLimit(Instant.parse("2026-09-23T07:00:00Z"), "slow"))
        .when(repositoryService)
        .list(false);
    mockMvc
        .perform(get("/api/v1/admin/repositories?refresh=false"))
        .andExpect(status().isTooManyRequests());
    doThrow(GitHubException.notFound("gone")).when(repositoryService).list(false);
    mockMvc
        .perform(get("/api/v1/admin/repositories?refresh=false"))
        .andExpect(status().isNotFound());
    doThrow(GitHubException.validation("bad")).when(repositoryService).list(false);
    mockMvc
        .perform(get("/api/v1/admin/repositories?refresh=false"))
        .andExpect(status().isBadRequest());
    doThrow(GitHubException.api(502, true, null, "down")).when(repositoryService).list(false);
    mockMvc
        .perform(get("/api/v1/admin/repositories?refresh=false"))
        .andExpect(status().isBadGateway());

    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/tracking")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest());
    doThrow(new IllegalStateException("boom")).when(repositoryService).get(13L);
    mockMvc
        .perform(get("/api/v1/admin/repositories/13"))
        .andExpect(status().isInternalServerError());
  }

  private static Repository withWatchers(Repository source, Integer watchers) {
    return new Repository(
        source.id(),
        source.githubId(),
        source.ownerId(),
        source.name(),
        source.fullName(),
        source.description(),
        source.visibility(),
        source.defaultBranch(),
        source.language(),
        source.fork(),
        source.archived(),
        source.stars(),
        watchers,
        source.forks(),
        source.openIssues(),
        source.contributors(),
        source.trackingEnabled(),
        source.githubCreatedAt(),
        source.githubUpdatedAt(),
        source.githubPushedAt(),
        source.lastCommitAt(),
        source.lastReleaseAt(),
        source.enrichedAt(),
        source.createdAt(),
        source.updatedAt());
  }
}
