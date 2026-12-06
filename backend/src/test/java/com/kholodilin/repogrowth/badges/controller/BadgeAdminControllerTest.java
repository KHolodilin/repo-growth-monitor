package com.kholodilin.repogrowth.badges.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.service.BadgeClickStatsService;
import com.kholodilin.repogrowth.badges.service.BadgeConfigFactory;
import com.kholodilin.repogrowth.badges.service.BadgeConfigValidator;
import com.kholodilin.repogrowth.badges.service.BadgeManagementService;
import com.kholodilin.repogrowth.badges.service.BadgePreviewService;
import com.kholodilin.repogrowth.badges.service.BadgePublicationService;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

class BadgeAdminControllerTest {
  BadgeManagementService management;
  BadgePreviewService previews;
  BadgePublicationService publication;
  BadgeClickStatsService clicks;
  EmbedCodeExporter embeds;
  BadgeConfigFactory configs;
  BadgeConfigValidator validator;
  RepositoryService repositories;
  OwnerAccessPolicy ownerAccess;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    management = mock(BadgeManagementService.class);
    previews = mock(BadgePreviewService.class);
    publication = mock(BadgePublicationService.class);
    clicks = mock(BadgeClickStatsService.class);
    embeds = mock(EmbedCodeExporter.class);
    configs = mock(BadgeConfigFactory.class);
    validator = mock(BadgeConfigValidator.class);
    repositories = mock(RepositoryService.class);
    ownerAccess = mock(OwnerAccessPolicy.class);
    AppUser admin =
        new AppUser(
            7L,
            "mock",
            "admin",
            "Admin",
            true,
            Instant.now(),
            Instant.now(),
            Instant.now(),
            List.of(AppRole.ADMIN));
    when(ownerAccess.requireAdmin(
            org.mockito.ArgumentMatchers.nullable(
                org.springframework.security.core.Authentication.class),
            anyLong()))
        .thenReturn(admin);
    mockMvc =
        standaloneSetup(
                new BadgeAdminController(
                    management,
                    previews,
                    publication,
                    clicks,
                    embeds,
                    configs,
                    validator,
                    repositories,
                    ownerAccess))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    when(validator.requireType(anyString())).thenAnswer(inv -> BadgeType.parse(inv.getArgument(0)));
    when(validator.requireTheme(anyString()))
        .thenAnswer(inv -> BadgeTheme.parse(inv.getArgument(0)));
    when(validator.requirePeriod(anyString()))
        .thenAnswer(
            inv -> com.kholodilin.repogrowth.badges.model.BadgePeriods.parse(inv.getArgument(0)));
    when(configs.create(
            any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
            any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(ProfileBadgeConfig.defaults());
    when(management.nameOf(any())).thenReturn(null);
  }

  @Test
  void listCreateGetUpdatePreviewPublicationAndClicks() throws Exception {
    when(repositories.owner(1L)).thenReturn(owner());
    BadgeRecord badge = sampleBadge(BadgeType.PROFILE);
    when(management.list(1L)).thenReturn(List.of(badge));
    when(management.get(5L)).thenReturn(badge);
    when(management.configOf(badge)).thenReturn(ProfileBadgeConfig.defaults());
    when(embeds.markdown(badge)).thenReturn("![](x)");
    when(management.create(
            eq(1L),
            eq(7L),
            eq("key-1"),
            eq(BadgeType.PROFILE),
            eq(BadgeTheme.LIGHT),
            eq(Period.D30),
            isNull(),
            any(),
            any()))
        .thenReturn(badge);
    when(management.update(
            eq(5L), eq(0L), eq(BadgeTheme.DARK), eq(Period.D7), isNull(), any(), any()))
        .thenReturn(badge);
    when(previews.preview(anyLong(), any(), any(), any(), any(), any(), anyBoolean()))
        .thenReturn(new BadgePreviewService.PreviewResult("<svg/>", "image/svg+xml", true));
    when(publication.setPublished(5L, false)).thenReturn(badge);
    when(clicks.badgeStats(5L, "90d"))
        .thenReturn(
            new BadgeClickStatsService.ClickStats(
                5L,
                "abc",
                "90d",
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 2, 1),
                1,
                2,
                3,
                4,
                List.of()));

    mockMvc.perform(get("/api/v1/admin/owners/1/badges")).andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/v1/admin/owners/1/badges")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "key-1")
                .content("{\"type\":\"PROFILE\",\"theme\":\"LIGHT\",\"period\":\"30d\"}")
                .principal(auth()))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/admin/badges/5"));
    mockMvc.perform(get("/api/v1/admin/badges/5")).andExpect(status().isOk());
    mockMvc
        .perform(
            put("/api/v1/admin/badges/5")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"theme\":\"DARK\",\"period\":\"7d\"}")
                .principal(auth()))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/v1/admin/owners/1/badge-previews")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"type\":\"PROFILE\",\"theme\":\"LIGHT\",\"period\":\"30d\",\"publicProjection\":false}")
                .principal(auth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.contentType").value("image/svg+xml"));
    mockMvc
        .perform(
            put("/api/v1/admin/badges/5/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"published\":false}")
                .principal(auth()))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            put("/api/v1/admin/badges/5/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .principal(auth()))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(get("/api/v1/admin/badges/5/clicks").param("period", "90d"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.periodClicks").value(2));
  }

  @Test
  void embedCodeMarkdownUsesIframeForTopRepositories() throws Exception {
    BadgeRecord profile = sampleBadge(BadgeType.PROFILE);
    when(management.get(5L)).thenReturn(profile);
    when(embeds.markdown(profile)).thenReturn("md");
    mockMvc
        .perform(get("/api/v1/admin/badges/5/embed-code"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.markdown").value("md"));

    BadgeRecord top =
        new BadgeRecord(
            6L,
            "top",
            1L,
            null,
            null,
            BadgeType.TOP_REPOSITORIES,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(management.get(6L)).thenReturn(top);
    when(embeds.markdown(top))
        .thenReturn(
            "[![Top repositories](https://app.example/api/v1/badges/top/image.svg?theme=light)]"
                + "(https://app.example/go/top)");
    mockMvc
        .perform(get("/api/v1/admin/badges/6/embed-code"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.markdown").value(org.hamcrest.Matchers.containsString("image.svg")))
        .andExpect(
            jsonPath("$.markdown")
                .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("iframe"))));
  }

  @Test
  void createRequiresAuthenticatedPrincipal() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/owners/1/badges")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"PROFILE\",\"theme\":\"LIGHT\",\"period\":\"30d\"}"))
        .andExpect(status().isUnauthorized());
  }

  private static GitHubOwner owner() {
    return new GitHubOwner(
        1L, 1L, "owner", OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH);
  }

  private static BadgeRecord sampleBadge(BadgeType type) {
    return new BadgeRecord(
        5L,
        "abc",
        1L,
        null,
        null,
        type,
        BadgeTheme.LIGHT,
        Period.D30,
        "{}",
        true,
        0L,
        0L,
        0L,
        Instant.EPOCH,
        Instant.EPOCH);
  }

  private static UsernamePasswordAuthenticationToken auth() {
    return new UsernamePasswordAuthenticationToken(
        new AppUserPrincipal(7L, "admin"), null, List.of());
  }
}
