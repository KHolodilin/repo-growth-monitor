package com.kholodilin.repogrowth.badges.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.badges.model.BadgeKitBlock;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeKitConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.service.BadgeClickStatsService;
import com.kholodilin.repogrowth.badges.service.BadgeConfigFactory;
import com.kholodilin.repogrowth.badges.service.BadgeConfigValidator;
import com.kholodilin.repogrowth.badges.service.BadgeKitService;
import com.kholodilin.repogrowth.badges.service.BadgeManagementService;
import com.kholodilin.repogrowth.badges.service.BadgePreviewService;
import com.kholodilin.repogrowth.badges.service.BadgePublicationService;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

class BadgeAdminControllerMutationTest {
  BadgeManagementService management;
  BadgeKitService kits;
  BadgePreviewService previews;
  BadgePublicationService publication;
  BadgeClickStatsService clicks;
  EmbedCodeExporter embeds;
  BadgeConfigFactory configs;
  BadgeConfigValidator validator;
  BadgeConfigCodec codec;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    management = mock(BadgeManagementService.class);
    kits = mock(BadgeKitService.class);
    previews = mock(BadgePreviewService.class);
    publication = mock(BadgePublicationService.class);
    clicks = mock(BadgeClickStatsService.class);
    embeds = mock(EmbedCodeExporter.class);
    configs = mock(BadgeConfigFactory.class);
    validator = mock(BadgeConfigValidator.class);
    codec = mock(BadgeConfigCodec.class);
    mockMvc =
        standaloneSetup(
                new BadgeAdminController(
                    management,
                    kits,
                    previews,
                    publication,
                    clicks,
                    embeds,
                    configs,
                    validator,
                    mock(RepositoryService.class),
                    codec))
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
    when(codec.readName(any())).thenReturn(null);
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
    mockMvc.perform(delete("/api/v1/admin/badge-kits/8")).andExpect(status().isNoContent());
    verify(publication).deleteKit(8L);
  }

  @Test
  void kitCreateDefaultsNullFlagsToTrueAndHonorsExplicitFalse() throws Exception {
    BadgeKitRecord kit =
        new BadgeKitRecord(
            8L,
            "kit",
            1L,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    ArgumentCaptor<BadgeKitConfig> configCaptor = ArgumentCaptor.forClass(BadgeKitConfig.class);
    when(kits.create(
            eq(1L),
            eq(7L),
            isNull(),
            eq(BadgeTheme.LIGHT),
            eq(Period.D30),
            isNull(),
            configCaptor.capture()))
        .thenReturn(kit);

    mockMvc
        .perform(
            post("/api/v1/admin/owners/1/badge-kits")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"theme\":\"LIGHT\",\"period\":\"30d\"}")
                .principal(auth()))
        .andExpect(status().isCreated());
    assertThat(configCaptor.getValue()).isEqualTo(new BadgeKitConfig(true, true, true, true, true));

    mockMvc
        .perform(
            post("/api/v1/admin/owners/1/badge-kits")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"theme\":\"LIGHT\",\"period\":\"30d\",\"includeCompactProfile\":false,"
                        + "\"includeRepositoryTraffic\":false,\"includePortfolioGrowth\":false,"
                        + "\"includeTopRepositories\":false}")
                .principal(auth()))
        .andExpect(status().isCreated());
    assertThat(configCaptor.getValue())
        .isEqualTo(new BadgeKitConfig(false, false, false, false, true));
  }

  @Test
  void updateKitUsesExistingVersionWhenAbsentAndSkipsPublicationWhenNull() throws Exception {
    BadgeKitRecord kit =
        new BadgeKitRecord(
            8L,
            "kit",
            1L,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            3,
            Instant.EPOCH,
            Instant.EPOCH);
    when(kits.get(8L)).thenReturn(kit);
    when(kits.configOf(kit)).thenReturn(BadgeKitConfig.defaults());
    when(kits.blocks(8L)).thenReturn(List.of());
    ArgumentCaptor<BadgeKitConfig> configCaptor = ArgumentCaptor.forClass(BadgeKitConfig.class);
    ArgumentCaptor<List<BadgeKitBlock>> blocksCaptor = ArgumentCaptor.forClass(List.class);
    when(kits.update(
            eq(8L),
            eq(3L),
            eq(BadgeTheme.DARK),
            eq(Period.D7),
            configCaptor.capture(),
            blocksCaptor.capture()))
        .thenReturn(kit);

    mockMvc
        .perform(
            put("/api/v1/admin/badge-kits/8")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"theme\":\"DARK\",\"period\":\"7d\",\"includeCompactProfile\":false,"
                        + "\"includeRepositoryTraffic\":true,\"includePortfolioGrowth\":false,"
                        + "\"includeTopRepositories\":true,"
                        + "\"blocks\":[{\"badgeId\":5,\"sortOrder\":2,\"enabled\":false}]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(8));

    assertThat(configCaptor.getValue())
        .isEqualTo(new BadgeKitConfig(false, true, false, true, true));
    assertThat(blocksCaptor.getValue()).containsExactly(new BadgeKitBlock(8L, 5L, 2, false));
    verify(publication, never()).setKitPublished(anyLong(), any(Boolean.class));
  }

  @Test
  void previewPublicProjectionDefaultsAndKitClicksBody() throws Exception {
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

    when(clicks.kitStats(8L, "7d"))
        .thenReturn(
            new BadgeClickStatsService.ClickStats(
                8L,
                null,
                "7d",
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 2, 1),
                9,
                8,
                7,
                6,
                List.of()));
    mockMvc
        .perform(get("/api/v1/admin/badge-kits/8/clicks").param("period", "7d"))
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
