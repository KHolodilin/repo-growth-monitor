package com.kholodilin.repogrowth.badges.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

class BadgeAdminControllerMutationTest {
  BadgeManagementService management;
  BadgePreviewService previews;
  BadgePublicationService publication;
  BadgeClickStatsService clicks;
  EmbedCodeExporter embeds;
  BadgeConfigFactory configs;
  BadgeConfigValidator validator;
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
    OwnerAccessPolicy ownerAccess = mock(OwnerAccessPolicy.class);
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
                    mock(RepositoryService.class),
                    ownerAccess))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    when(validator.requireType(any())).thenAnswer(inv -> BadgeType.parse(inv.getArgument(0)));
    when(validator.requireTheme(any())).thenAnswer(inv -> BadgeTheme.parse(inv.getArgument(0)));
    when(validator.requirePeriod(any()))
        .thenAnswer(
            inv -> com.kholodilin.repogrowth.badges.model.BadgePeriods.parse(inv.getArgument(0)));
    when(configs.create(
            any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
            any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(ProfileBadgeConfig.defaults());
    when(management.nameOf(any())).thenReturn(null);
  }

  @Test
  void listGetUpdateAndPublicationReturnBodies() throws Exception {
    BadgeRecord badge = sample();
    when(management.list(1L)).thenReturn(List.of(badge));
    when(management.get(5L)).thenReturn(badge);
    when(management.configOf(badge)).thenReturn(ProfileBadgeConfig.defaults());
    when(embeds.markdown(badge)).thenReturn("md");
    when(management.update(
            eq(5L), eq(0L), eq(BadgeTheme.DARK), eq(Period.D7), isNull(), any(), any()))
        .thenReturn(badge);
    when(publication.setPublished(5L, true)).thenReturn(badge);
    when(clicks.badgeStats(5L, "30d"))
        .thenReturn(
            new BadgeClickStatsService.ClickStats(
                5L,
                "abc",
                "30d",
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 2, 1),
                1,
                2,
                3,
                4,
                List.of()));

    mockMvc
        .perform(get("/api/v1/admin/owners/1/badges"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(5))
        .andExpect(jsonPath("$.items[0].publicId").value("abc"));
    mockMvc
        .perform(get("/api/v1/admin/badges/5"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.embedCode").value("md"));
    mockMvc
        .perform(
            put("/api/v1/admin/badges/5")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"theme\":\"DARK\",\"period\":\"7d\"}")
                .principal(auth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(5));
    mockMvc
        .perform(
            put("/api/v1/admin/badges/5/publication")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"published\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.published").value(true));
    mockMvc
        .perform(get("/api/v1/admin/badges/5/clicks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.periodClicks").value(2));
    mockMvc.perform(delete("/api/v1/admin/badges/5")).andExpect(status().isNoContent());
    verify(publication).deleteBadge(5L);
  }

  @Test
  void previewPublicProjectionDefaultsAndBadgeClicksPeriod() throws Exception {
    when(previews.preview(anyLong(), any(), any(), any(), any(), any(), eq(true)))
        .thenReturn(new BadgePreviewService.PreviewResult("<svg/>", "image/svg+xml", true));
    mockMvc
        .perform(
            post("/api/v1/admin/owners/1/badge-previews")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"PROFILE\",\"theme\":\"LIGHT\",\"period\":\"30d\"}")
                .principal(auth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.svg").value("<svg/>"));
    verify(previews).preview(eq(1L), any(), any(), any(), any(), any(), eq(true));

    when(previews.preview(anyLong(), any(), any(), any(), any(), any(), eq(false)))
        .thenReturn(new BadgePreviewService.PreviewResult("<svg2/>", "image/svg+xml", false));
    mockMvc
        .perform(
            post("/api/v1/admin/owners/1/badge-previews")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"type\":\"PROFILE\",\"theme\":\"LIGHT\",\"period\":\"30d\",\"publicProjection\":false}")
                .principal(auth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.publicProjection").value(false));

    when(management.get(5L)).thenReturn(sample());
    when(clicks.badgeStats(5L, "7d"))
        .thenReturn(
            new BadgeClickStatsService.ClickStats(
                5L,
                "abc",
                "7d",
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 2, 1),
                9,
                8,
                7,
                6,
                List.of()));
    mockMvc
        .perform(get("/api/v1/admin/badges/5/clicks").param("period", "7d"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.periodClicks").value(8));
  }

  private static BadgeRecord sample() {
    return new BadgeRecord(
        5L,
        "abc",
        1L,
        null,
        null,
        BadgeType.PROFILE,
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
