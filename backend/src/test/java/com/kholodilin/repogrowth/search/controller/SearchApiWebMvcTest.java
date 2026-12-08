package com.kholodilin.repogrowth.search.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.CompetitorCard;
import com.kholodilin.repogrowth.catalog.service.HealthCheckItem;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.model.kpi.KpiScope;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.ResourceAccessPolicy;
import com.kholodilin.repogrowth.search.model.SearchQuery;
import com.kholodilin.repogrowth.search.model.SearchRun;
import com.kholodilin.repogrowth.search.model.SearchRunStatus;
import com.kholodilin.repogrowth.search.service.CompetitorCardService;
import com.kholodilin.repogrowth.search.service.SearchKpiService;
import com.kholodilin.repogrowth.search.service.SearchQueryService;
import com.kholodilin.repogrowth.support.WebMvcKpiFixtures;
import com.kholodilin.repogrowth.support.WebMvcTestSecurityConfig;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {SearchResourceController.class, SearchQueryController.class})
@Import(WebMvcTestSecurityConfig.class)
class SearchApiWebMvcTest {

  @Autowired MockMvc mockMvc;
  @MockitoBean SearchQueryService searchQueryService;
  @MockitoBean PublicationService publicationService;
  @MockitoBean CurrentUserAccess currentUserAccess;
  @MockitoBean SearchKpiService searchKpiService;
  @MockitoBean CompetitorCardService competitorCardService;
  @MockitoBean ResourceAccessPolicy resourceAccessPolicy;
  @MockitoBean RepositoryService repositoryService;

  private SearchQuery query;

  @BeforeEach
  void stubs() {
    Instant now = Instant.parse("2026-09-23T06:00:00Z");
    query = new SearchQuery(5L, 13L, "outbox", "outbox language:java", true, 50, now, now);
    doNothing()
        .when(resourceAccessPolicy)
        .requireReadable(anyLong(), any(PublicationService.Module.class));
    doNothing()
        .when(resourceAccessPolicy)
        .requireAction(
            anyLong(),
            any(ResourceAccessPolicy.ResourceAction.class),
            any(PublicationService.Module.class));
    when(resourceAccessPolicy.filterReadable(any(), any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(searchQueryService.create(eq(13L), any(), any(), any(), any())).thenReturn(query);
    when(searchQueryService.update(eq(5L), any(), any(), any(), any())).thenReturn(query);
    when(searchQueryService.getQuery(5L)).thenReturn(query);
    SearchRun searchRun =
        new SearchRun(
            9L,
            5L,
            13L,
            LocalDate.of(2026, 9, 23),
            SearchRunStatus.SUCCESS,
            1,
            null,
            null,
            null,
            now,
            now,
            now,
            80,
            4,
            "SUCCESS",
            "best_match",
            null,
            null);
    SearchQueryService.SearchRunResults results =
        new SearchQueryService.SearchRunResults(searchRun, query, List.of());
    when(searchQueryService.history(5L))
        .thenReturn(
            new SearchQueryService.SearchHistory(
                query, 4, null, 1, 2, 2, "stars", List.of(), now, "SUCCESS", "SUCCESS", 80,
                List.of()));
    when(searchQueryService.visibility(13L)).thenReturn(List.of());
    when(searchQueryService.latestResults(5L)).thenReturn(results);
    when(searchQueryService.results(9L)).thenReturn(results);
    when(searchQueryService.series(5L)).thenReturn(new SearchQueryService.SearchSeries(List.of()));
    when(competitorCardService.card(5L, 1L))
        .thenReturn(
            new CompetitorCard(
                1L,
                "other/repo",
                "A neighbor worth reading",
                "https://github.com/other/repo",
                List.of("kafka"),
                List.of(new HealthCheckItem("Repository description exists", true)),
                List.of(new CompetitorCard.CompetitorPoint(LocalDate.of(2026, 9, 23), 10, 2))));
    when(searchKpiService.ownerKpi(anyLong(), any(), anyString()))
        .thenReturn(WebMvcKpiFixtures.search(KpiScope.OWNER, "1"));
    when(searchKpiService.repositoryKpi(anyLong(), anyString()))
        .thenReturn(WebMvcKpiFixtures.search(KpiScope.REPOSITORY, "13"));
    when(searchKpiService.repositoryQueriesWithHistory(eq(13L), anyBoolean(), any(Integer.class)))
        .thenReturn(
            List.of(
                new SearchQueryService.SearchHistory(
                    query, 4, null, 1, 2, 2, "stars", List.of(), now, "SUCCESS", "SUCCESS", 80,
                    List.of())));
    com.kholodilin.repogrowth.catalog.model.Repository repository =
        new com.kholodilin.repogrowth.catalog.model.Repository(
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
    when(repositoryService.list(false)).thenReturn(List.of(repository));
    when(repositoryService.owner(1L))
        .thenReturn(
            new com.kholodilin.repogrowth.catalog.model.GitHubOwner(
                1L,
                1L,
                "acme",
                com.kholodilin.repogrowth.catalog.model.OwnerType.USER,
                null,
                "https://github.com/acme",
                now,
                now));
  }

  @Test
  void searchCrudHistoryAndDeleteVerifyService() throws Exception {
    mockMvc
        .perform(get("/api/v1/repositories/13/search-queries"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].query.id").value(5));
    mockMvc
        .perform(
            post("/api/v1/repositories/13/search-queries")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"q\",\"query\":\"outbox\",\"enabled\":true,\"resultLimit\":50}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(5));
    mockMvc
        .perform(
            put("/api/v1/search-queries/5")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"q\",\"query\":\"outbox\",\"enabled\":true,\"resultLimit\":50}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(5));
    mockMvc.perform(delete("/api/v1/search-queries/5")).andExpect(status().isOk());
    verify(searchQueryService).delete(5L);

    mockMvc.perform(get("/api/v1/search-queries/5")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/search-queries/5/history")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/repositories/13/search-visibility")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/search-queries/5/results")).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/search-queries/5/series"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.series").isEmpty());
    mockMvc
        .perform(get("/api/v1/search-queries/5/competitors/1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fullName").value("other/repo"))
        .andExpect(jsonPath("$.points[0].stars").value(10));
    mockMvc.perform(get("/api/v1/search-runs/9/results")).andExpect(status().isOk());
  }

  @Test
  void searchKpiReturnsTypedMetrics() throws Exception {
    mockMvc
        .perform(get("/api/v1/owners/1/search/kpi"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scope").value("OWNER"))
        .andExpect(jsonPath("$.metrics.top3.kpi.value").value(3));
    mockMvc
        .perform(get("/api/v1/repositories/13/search/kpi"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scope").value("REPOSITORY"))
        .andExpect(jsonPath("$.scopeId").value("13"));
  }

  @Test
  void ownerSearchKpiNotFoundWhenNoReadableRepositories() throws Exception {
    when(resourceAccessPolicy.filterReadable(any(), any())).thenReturn(List.of());
    mockMvc
        .perform(get("/api/v1/owners/1/search/kpi"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }
}
