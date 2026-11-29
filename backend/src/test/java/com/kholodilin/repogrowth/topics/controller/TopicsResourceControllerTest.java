package com.kholodilin.repogrowth.topics.controller;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.CompetitorCard;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import com.kholodilin.repogrowth.identity.security.ResourceAccessPolicy;
import com.kholodilin.repogrowth.topics.model.TopicWatch;
import com.kholodilin.repogrowth.topics.service.TopicCompetitorService;
import com.kholodilin.repogrowth.topics.service.TopicVisibilityService;
import com.kholodilin.repogrowth.topics.service.TopicsKpiService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

class TopicsResourceControllerTest {

  ResourceAccessPolicy access;
  TopicVisibilityService topics;
  TopicCompetitorService competitors;
  TopicsKpiService kpi;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    access = mock(ResourceAccessPolicy.class);
    topics = mock(TopicVisibilityService.class);
    competitors = mock(TopicCompetitorService.class);
    kpi = mock(TopicsKpiService.class);
    mockMvc =
        standaloneSetup(
                new TopicsResourceController(
                    access, mock(RepositoryService.class), kpi, topics, competitors))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void watchEndpointsRequireAccessAndUseScope() throws Exception {
    TopicWatch all =
        new TopicWatch(
            7L, 13L, "java", null, "stars", "desc", true, 50, Instant.now(), Instant.now());
    TopicWatch language =
        new TopicWatch(
            8L, 13L, "rust", "Rust", "stars", "desc", true, 50, Instant.now(), Instant.now());
    when(topics.getWatch(7L)).thenReturn(all);
    when(topics.getWatch(8L)).thenReturn(language);
    doNothing().when(access).requireReadable(13L, PublicationService.Module.TOPICS);
    when(kpi.repositoryWatchesWithHistory(anyLong(), anyString(), anyBoolean(), anyInt()))
        .thenReturn(List.of());
    when(competitors.series(eq(13L), eq("java"), eq("all"))).thenReturn(List.of());
    when(competitors.card(eq(13L), eq("rust"), eq("language"), eq(99L)))
        .thenReturn(
            new CompetitorCard(
                99L,
                "other/repo",
                "desc",
                "https://github.com/other/repo",
                List.of("rust"),
                List.of(),
                List.of(new CompetitorCard.CompetitorPoint(LocalDate.of(2026, 11, 9), 10, 1))));

    mockMvc
        .perform(get("/api/v1/repositories/13/topic-watches").param("include", "history"))
        .andExpect(status().isOk());
    verify(access).requireReadable(13L, PublicationService.Module.TOPICS);
    verify(kpi).repositoryWatchesWithHistory(13L, "all", true, 50);

    mockMvc
        .perform(get("/api/v1/topic-watches/7"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(7))
        .andExpect(jsonPath("$.repositoryId").value(13))
        .andExpect(jsonPath("$.topic").value("java"));
    mockMvc.perform(get("/api/v1/topic-watches/7/series")).andExpect(status().isOk());
    verify(competitors).series(13L, "java", "all");

    mockMvc
        .perform(get("/api/v1/topic-watches/8/competitors/99").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.githubRepositoryId").value(99))
        .andExpect(jsonPath("$.fullName").value("other/repo"))
        .andExpect(jsonPath("$.points[0].stars").value(10));
    verify(competitors).card(13L, "rust", "language", 99L);
  }

  @Test
  void forbiddenAccessStopsFurtherProcessing() throws Exception {
    TopicWatch watch =
        new TopicWatch(
            7L, 13L, "java", null, "stars", "desc", true, 50, Instant.now(), Instant.now());
    when(topics.getWatch(7L)).thenReturn(watch);
    doThrow(ApiException.forbidden("Forbidden"))
        .when(access)
        .requireReadable(13L, PublicationService.Module.TOPICS);

    mockMvc.perform(get("/api/v1/topic-watches/7")).andExpect(status().isForbidden());
    mockMvc.perform(get("/api/v1/topic-watches/7/series")).andExpect(status().isForbidden());
    mockMvc.perform(get("/api/v1/repositories/13/topic-watches")).andExpect(status().isForbidden());

    verify(competitors, never()).series(anyLong(), anyString(), anyString());
    verify(kpi, never())
        .repositoryWatchesWithHistory(anyLong(), anyString(), anyBoolean(), anyInt());
  }

  @Test
  void unknownWatchReturnsNotFoundWithoutCompetitorLookup() throws Exception {
    when(topics.getWatch(404L)).thenThrow(ApiException.notFound("Watch not found"));

    mockMvc.perform(get("/api/v1/topic-watches/404")).andExpect(status().isNotFound());
    mockMvc
        .perform(get("/api/v1/topic-watches/404/competitors/99"))
        .andExpect(status().isNotFound());

    verify(access, never()).requireReadable(anyLong(), eq(PublicationService.Module.TOPICS));
    verify(competitors, never()).card(anyLong(), anyString(), anyString(), anyLong());
  }
}
