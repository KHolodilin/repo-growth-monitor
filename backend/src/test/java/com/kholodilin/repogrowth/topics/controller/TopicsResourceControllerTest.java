package com.kholodilin.repogrowth.topics.controller;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import com.kholodilin.repogrowth.identity.security.ResourceAccessPolicy;
import com.kholodilin.repogrowth.search.service.CompetitorCardService;
import com.kholodilin.repogrowth.topics.model.TopicWatch;
import com.kholodilin.repogrowth.topics.service.TopicCompetitorService;
import com.kholodilin.repogrowth.topics.service.TopicVisibilityService;
import com.kholodilin.repogrowth.topics.service.TopicsKpiService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
        .thenReturn(mock(CompetitorCardService.CompetitorCard.class));

    mockMvc
        .perform(get("/api/v1/repositories/13/topic-watches").param("include", "history"))
        .andExpect(status().isOk());
    verify(kpi).repositoryWatchesWithHistory(13L, "all", true, 50);

    mockMvc.perform(get("/api/v1/topic-watches/7")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/topic-watches/7/series")).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/topic-watches/8/competitors/99"))
        .andExpect(status().isOk());
  }
}
