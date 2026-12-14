package com.kholodilin.repogrowth.events.controller;

import static org.mockito.ArgumentMatchers.any;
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
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.events.model.GrowthEvent;
import com.kholodilin.repogrowth.events.model.GrowthEventSetting;
import com.kholodilin.repogrowth.events.service.GrowthEventService;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.ResourceAccessPolicy;
import com.kholodilin.repogrowth.support.WebMvcTestSecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = EventsResourceController.class)
@Import(WebMvcTestSecurityConfig.class)
class EventsApiWebMvcTest {

  @Autowired MockMvc mockMvc;
  @MockitoBean GrowthEventService growthEventService;
  @MockitoBean PublicationService publicationService;
  @MockitoBean ResourceAccessPolicy resourceAccessPolicy;
  @MockitoBean CurrentUserAccess currentUserAccess;
  @MockitoBean RepositoryService repositoryService;

  private GrowthEvent event;

  @BeforeEach
  void stubs() {
    Instant now = Instant.parse("2026-09-23T06:00:00Z");
    event =
        new GrowthEvent(
            1L,
            13L,
            now,
            "PROMOTION",
            "LINKEDIN_POST",
            "Posted",
            null,
            null,
            "MANUAL",
            null,
            now,
            now);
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
    doNothing()
        .when(resourceAccessPolicy)
        .requireAction(
            anyLong(),
            any(ResourceAccessPolicy.ResourceAction.class),
            any(PublicationService.Module.class));
    when(resourceAccessPolicy.filterReadable(any(), any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(growthEventService.list(eq(13L), anyString())).thenReturn(List.of(event));
    when(growthEventService.createManual(eq(13L), any(), any(), any(), any(), any()))
        .thenReturn(event);
    when(growthEventService.updateManual(eq(1L), any(), any(), any(), any(), any()))
        .thenReturn(event);
    when(growthEventService.settings(13L))
        .thenReturn(List.of(new GrowthEventSetting(13L, "STAR_MILESTONE", true, now, now)));
    when(growthEventService.updateSettings(eq(13L), any()))
        .thenReturn(List.of(new GrowthEventSetting(13L, "STAR_MILESTONE", false, now, now)));
    when(growthEventService.get(1L)).thenReturn(event);
    when(currentUserAccess.canSeePrivateRepositories()).thenReturn(true);
    when(repositoryService.get(13L)).thenReturn(repository);
    when(repositoryService.list(false)).thenReturn(List.of(repository));
    when(repositoryService.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "acme", OwnerType.USER, null, "https://github.com/acme", now, now));
  }

  @Test
  void growthEventCrudAndDeleteVerifyService() throws Exception {
    mockMvc
        .perform(get("/api/v1/repositories/13/growth-events"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(1))
        .andExpect(jsonPath("$[0].title").value("Posted"));
    mockMvc
        .perform(
            post("/api/v1/repositories/13/growth-events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"type\":\"CUSTOM\",\"eventAt\":\"2026-09-22T12:00:00Z\",\"title\":\"Posted\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(1));
    mockMvc
        .perform(
            put("/api/v1/growth-events/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"type\":\"CUSTOM\",\"eventAt\":\"2026-09-22T12:00:00Z\",\"title\":\"Updated\"}"))
        .andExpect(status().isOk());
    mockMvc.perform(delete("/api/v1/growth-events/1")).andExpect(status().isOk());
    verify(growthEventService).deleteManual(1L);

    mockMvc
        .perform(get("/api/v1/repositories/13/growth-event-settings"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].eventType").value("STAR_MILESTONE"));
    mockMvc
        .perform(
            put("/api/v1/repositories/13/growth-event-settings")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"eventType\":\"STAR_MILESTONE\",\"enabled\":false}]"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].enabled").value(false));

    mockMvc
        .perform(get("/api/v1/owners/1/growth-events"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].title").value("Posted"));
  }

  @Test
  void growthEventSettingsStayPrivateToOperators() throws Exception {
    when(currentUserAccess.canSeePrivateRepositories()).thenReturn(false);
    when(currentUserAccess.authenticated()).thenReturn(false);
    mockMvc
        .perform(get("/api/v1/repositories/13/growth-event-settings"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    when(currentUserAccess.authenticated()).thenReturn(true);
    mockMvc
        .perform(get("/api/v1/repositories/13/growth-event-settings"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void ownerEventsNotFoundWhenNoReadableRepositories() throws Exception {
    when(resourceAccessPolicy.filterReadable(any(), any())).thenReturn(List.of());
    mockMvc
        .perform(get("/api/v1/owners/1/growth-events"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }
}
