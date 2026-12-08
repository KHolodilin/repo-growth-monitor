package com.kholodilin.repogrowth.topics.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.CompetitorCard;
import com.kholodilin.repogrowth.catalog.service.HealthCheckItem;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.model.kpi.KpiScope;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.ResourceAccessPolicy;
import com.kholodilin.repogrowth.support.WebMvcKpiFixtures;
import com.kholodilin.repogrowth.support.WebMvcTestSecurityConfig;
import com.kholodilin.repogrowth.topics.model.TopicRun;
import com.kholodilin.repogrowth.topics.model.TopicRunStatus;
import com.kholodilin.repogrowth.topics.model.TopicWatch;
import com.kholodilin.repogrowth.topics.service.TopicCompetitorService;
import com.kholodilin.repogrowth.topics.service.TopicVisibilityService;
import com.kholodilin.repogrowth.topics.service.TopicsKpiService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {TopicsResourceController.class, TopicVisibilityController.class})
@Import(WebMvcTestSecurityConfig.class)
class TopicsApiWebMvcTest {

  @Autowired MockMvc mockMvc;
  @MockitoBean TopicVisibilityService topicVisibilityService;
  @MockitoBean PublicationService publicationService;
  @MockitoBean CurrentUserAccess currentUserAccess;
  @MockitoBean TopicCompetitorService topicCompetitorService;
  @MockitoBean TopicsKpiService topicsKpiService;
  @MockitoBean ResourceAccessPolicy resourceAccessPolicy;
  @MockitoBean RepositoryService repositoryService;

  @BeforeEach
  void stubs() {
    Instant now = Instant.parse("2026-09-23T06:00:00Z");
    TopicWatch watch = new TopicWatch(7L, 13L, "outbox", null, "stars", "desc", true, 50, now, now);
    Repository repository =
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
    doNothing()
        .when(resourceAccessPolicy)
        .requireReadable(anyLong(), any(PublicationService.Module.class));
    when(resourceAccessPolicy.filterReadable(any(), any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(topicVisibilityService.getWatch(7L)).thenReturn(watch);
    TopicRun topicRun =
        new TopicRun(
            3L,
            7L,
            13L,
            LocalDate.of(2026, 9, 23),
            TopicRunStatus.SUCCESS,
            1,
            null,
            null,
            null,
            now,
            now,
            now,
            170,
            24,
            null,
            null);
    TopicVisibilityService.TopicHistory history =
        new TopicVisibilityService.TopicHistory(
            watch, 24, null, null, null, 24, List.of(), now, "SUCCESS", 170, List.of());
    TopicVisibilityService.TopicRunResults topicResults =
        new TopicVisibilityService.TopicRunResults(topicRun, watch, List.of());
    when(topicVisibilityService.visibility(eq(13L), anyString())).thenReturn(List.of(history));
    when(topicVisibilityService.history(7L)).thenReturn(history);
    when(topicVisibilityService.latestResults(7L)).thenReturn(topicResults);
    when(topicVisibilityService.historyByTopic(eq(13L), eq("outbox"), anyString()))
        .thenReturn(history);
    when(topicVisibilityService.latestResultsByTopic(eq(13L), eq("outbox"), anyString()))
        .thenReturn(topicResults);
    when(topicVisibilityService.results(3L)).thenReturn(topicResults);
    when(topicCompetitorService.card(eq(13L), eq("outbox"), eq("all"), eq(2L)))
        .thenReturn(
            new CompetitorCard(
                2L,
                "big/outbox",
                "A neighbor worth reading",
                "https://github.com/big/outbox",
                List.of("kafka"),
                List.of(new HealthCheckItem("Repository description exists", true)),
                List.of(new CompetitorCard.CompetitorPoint(LocalDate.of(2026, 9, 23), 10, 2))));
    when(topicCompetitorService.series(13L, "outbox", "language"))
        .thenReturn(
            List.of(
                new TopicCompetitorService.RankSeries(
                    2L,
                    "big/outbox",
                    List.of(new TopicCompetitorService.RankPoint(LocalDate.of(2026, 9, 23), 1)))));
    when(topicsKpiService.ownerKpi(anyLong(), any(), anyString(), anyString()))
        .thenReturn(WebMvcKpiFixtures.topics(KpiScope.OWNER, "1", "all"));
    when(topicsKpiService.repositoryKpi(anyLong(), anyString(), anyString()))
        .thenReturn(WebMvcKpiFixtures.topics(KpiScope.REPOSITORY, "13", "language"));
    when(repositoryService.list(false)).thenReturn(List.of(repository));
    when(repositoryService.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "acme", OwnerType.USER, null, "https://github.com/acme", now, now));
  }

  @Test
  void topicsVisibilityHistoryAndCompetitors() throws Exception {
    mockMvc
        .perform(get("/api/v1/repositories/13/topics-visibility"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].watch.id").value(7));
    mockMvc
        .perform(get("/api/v1/topic-watches/7/history"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.watch.id").value(7));
    mockMvc.perform(get("/api/v1/topic-watches/7/results")).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/repositories/13/topics/outbox/history"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/repositories/13/topics/outbox/results"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/repositories/13/topics/outbox/series?scope=language"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].points[0].position").value(1));
    mockMvc
        .perform(get("/api/v1/repositories/13/topics/outbox/competitors/2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fullName").value("big/outbox"))
        .andExpect(jsonPath("$.points[0].stars").value(10));
    mockMvc.perform(get("/api/v1/topic-runs/3/results")).andExpect(status().isOk());
  }

  @Test
  void topicsKpiReturnsTypedMetrics() throws Exception {
    mockMvc
        .perform(get("/api/v1/owners/1/topics/kpi"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scope").value("OWNER"))
        .andExpect(jsonPath("$.metrics.top3.kpi.value").value(4));
    mockMvc
        .perform(get("/api/v1/repositories/13/topics/kpi?scope=language"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.topicScope").value("language"));
  }

  @Test
  void ownerTopicsKpiNotFoundWhenNoReadableRepositories() throws Exception {
    when(resourceAccessPolicy.filterReadable(any(), any())).thenReturn(List.of());
    mockMvc
        .perform(get("/api/v1/owners/1/topics/kpi"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }
}
