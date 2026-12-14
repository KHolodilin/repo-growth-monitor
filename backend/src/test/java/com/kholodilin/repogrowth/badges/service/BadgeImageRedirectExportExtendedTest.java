package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgeRateLimitedException;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeSvgCacheKey;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.CachedSvg;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.render.SvgBadgeRendererRegistry;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeClickTracker;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeLoadTracker;
import com.kholodilin.repogrowth.badges.util.BadgeConfigCodec;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BadgeImageRedirectExportExtendedTest {
  @Test
  void imageRateLimitSizeLimitTrackerFailureAndInvalidate() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    BadgeMetricsSnapshotService snapshots = mock(BadgeMetricsSnapshotService.class);
    BadgeRenderModelFactory models = mock(BadgeRenderModelFactory.class);
    SvgBadgeRendererRegistry renderers = mock(SvgBadgeRendererRegistry.class);
    BadgeLoadTracker tracker = mock(BadgeLoadTracker.class);
    LoadingCache<BadgeSvgCacheKey, CachedSvg> cache = Caffeine.newBuilder().build(k -> null);
    Bucket bucket =
        Bucket.builder()
            .addLimit(
                Bandwidth.builder().capacity(1).refillGreedy(1, Duration.ofMinutes(10)).build())
            .build();
    BadgeImageService service =
        new BadgeImageService(
            new BadgePublicRenderDependencies(
                badges, codec, validator, snapshots, models, tracker, bucket),
            renderers,
            cache,
            new AtomicLong(1),
            new BadgesSettings(null, 1, Duration.ofMinutes(10), 20, 30));

    BadgeRecord published =
        new BadgeRecord(
            2L,
            "p1",
            1L,
            null,
            null,
            BadgeType.VIEW_COUNTER,
            BadgeTheme.LIGHT,
            Period.D30,
            codec.write(ViewCounterConfig.defaults()),
            true,
            1,
            4,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("p1")).thenReturn(Optional.of(published));
    when(validator.requireTheme("LIGHT")).thenReturn(BadgeTheme.LIGHT);
    when(validator.requireTheme("DARK")).thenReturn(BadgeTheme.DARK);
    when(validator.requirePeriod("30d")).thenReturn(Period.D30);
    when(validator.requirePeriod("7d")).thenReturn(Period.D7);
    when(snapshots.build(any(), any(), any(), any(), anyLong(), any(), anyLong(), eq(true)))
        .thenReturn(
            new BadgeMetricsSnapshot(
                BadgeType.VIEW_COUNTER,
                BadgeTheme.LIGHT,
                Period.D30,
                "owner",
                null,
                ViewCounterConfig.defaults(),
                Map.of(),
                Map.of(),
                List.of(),
                null,
                null,
                List.of(),
                0,
                4L,
                true));
    when(models.from(any())).thenReturn(new ViewCounterModel(BadgeTheme.LIGHT, "Profile views", 4));
    when(renderers.render(eq(BadgeType.VIEW_COUNTER), any()))
        .thenReturn("<svg>" + "x".repeat(100) + "</svg>");

    assertThatThrownBy(() -> service.image("p1", null, null, true))
        .isInstanceOf(ApiException.class);

    BadgeImageService ok =
        new BadgeImageService(
            new BadgePublicRenderDependencies(
                badges,
                codec,
                validator,
                snapshots,
                models,
                tracker,
                Bucket.builder()
                    .addLimit(
                        Bandwidth.builder()
                            .capacity(10)
                            .refillGreedy(10, Duration.ofMinutes(1))
                            .build())
                    .build()),
            renderers,
            cache,
            new AtomicLong(1),
            new BadgesSettings(null, 10, Duration.ofMinutes(1), 10_000, 30));
    when(renderers.render(eq(BadgeType.VIEW_COUNTER), any())).thenReturn("<svg>ok</svg>");
    doThrow(new RuntimeException("analytics")).when(tracker).track(2L);
    assertThat(ok.image("p1", BadgeTheme.DARK, Period.D7, true).svg()).contains("ok");
    ok.invalidatePublicId("p1");

    Bucket empty =
        Bucket.builder()
            .addLimit(Bandwidth.builder().capacity(1).refillGreedy(1, Duration.ofHours(1)).build())
            .build();
    empty.tryConsume(1);
    BadgeImageService limited =
        new BadgeImageService(
            new BadgePublicRenderDependencies(
                badges, codec, validator, snapshots, models, tracker, empty),
            renderers,
            cache,
            new AtomicLong(1),
            new BadgesSettings(null, 10, Duration.ofMinutes(1), 10_000, 30));
    assertThatThrownBy(() -> limited.image("p1", null, null, false))
        .isInstanceOf(BadgeRateLimitedException.class);
  }

  @Test
  void redirectDestinationsOverridesAndClickFailure() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    RepositoryService repositories = mock(RepositoryService.class);
    BadgeClickTracker clicks = mock(BadgeClickTracker.class);
    Bucket bucket =
        Bucket.builder()
            .addLimit(
                Bandwidth.builder().capacity(100).refillGreedy(100, Duration.ofMinutes(1)).build())
            .build();
    BadgeRedirectService service =
        new BadgeRedirectService(
            badges,
            clicks,
            new AppSettings("UTC", "https://app.example/", null),
            new BadgesSettings("https://override.example/", 100, Duration.ofMinutes(1), 1000, 30),
            bucket,
            new BadgeRedirectDestination(repositories));

    when(repositories.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "owner", OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH));
    BadgeRecord views =
        new BadgeRecord(
            4L,
            "v1",
            1L,
            null,
            null,
            BadgeType.VIEW_COUNTER,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("v1")).thenReturn(Optional.of(views));
    doThrow(new RuntimeException("x")).when(clicks).track(4L);
    assertThat(service.redirect("v1", true).toString()).isEqualTo("https://override.example/owner");

    BadgeRecord top =
        new BadgeRecord(
            5L,
            "t1",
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
    when(badges.findByPublicId("t1")).thenReturn(Optional.of(top));
    assertThat(service.redirect("t1", false).toString()).endsWith("/owner");

    BadgeRecord repoMissing =
        new BadgeRecord(
            6L,
            "r0",
            1L,
            null,
            null,
            BadgeType.REPOSITORY,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("r0")).thenReturn(Optional.of(repoMissing));
    assertThat(service.redirect("r0", false).toString()).endsWith("/owner");

    when(repositories.owner(2L))
        .thenReturn(
            new GitHubOwner(
                2L, 2L, "api", OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH));
    BadgeRecord reserved =
        new BadgeRecord(
            7L,
            "bad",
            2L,
            null,
            null,
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("bad")).thenReturn(Optional.of(reserved));
    assertThatThrownBy(() -> service.redirect("bad", false)).isInstanceOf(ApiException.class);

    when(repositories.get(9L))
        .thenReturn(
            new Repository(
                9L,
                9L,
                1L,
                "..",
                "owner/..",
                "",
                "PUBLIC",
                "main",
                "Java",
                false,
                false,
                1,
                1,
                1,
                0,
                0,
                true,
                Instant.EPOCH,
                Instant.EPOCH,
                Instant.EPOCH,
                Instant.EPOCH,
                null,
                null,
                Instant.EPOCH,
                Instant.EPOCH));
    BadgeRecord badRepo =
        new BadgeRecord(
            8L,
            "rr",
            1L,
            9L,
            null,
            BadgeType.REPOSITORY,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("rr")).thenReturn(Optional.of(badRepo));
    assertThatThrownBy(() -> service.redirect("rr", false)).isInstanceOf(ApiException.class);

    Bucket empty =
        Bucket.builder()
            .addLimit(Bandwidth.builder().capacity(1).refillGreedy(1, Duration.ofHours(1)).build())
            .build();
    empty.tryConsume(1);
    BadgeRedirectService limited =
        new BadgeRedirectService(
            badges,
            clicks,
            new AppSettings("UTC", null, null),
            new BadgesSettings(null, 1, Duration.ofHours(1), 1000, 30),
            empty,
            new BadgeRedirectDestination(repositories));
    assertThatThrownBy(() -> limited.redirect("v1", false))
        .isInstanceOf(BadgeRateLimitedException.class);
  }

  @Test
  void embedExporterCoversAutoPortfolioHtmlAndBlankBase() {
    EmbedCodeExporter blank =
        new EmbedCodeExporter(
            new AppSettings("UTC", null, null),
            new BadgesSettings("  ", 10, Duration.ofMinutes(1), 1000, 30));
    assertThat(blank.baseUrl()).isEmpty();
    assertThat(blank.redirectUrl("abc")).isEqualTo("/go/abc");

    EmbedCodeExporter slash =
        new EmbedCodeExporter(
            new AppSettings("UTC", "https://app.example/", null),
            new BadgesSettings(null, 10, Duration.ofMinutes(1), 1000, 30));
    BadgeRecord autoPortfolio =
        new BadgeRecord(
            1L,
            "pf",
            1L,
            null,
            null,
            BadgeType.PORTFOLIO_GROWTH,
            BadgeTheme.AUTO,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    assertThat(slash.markdown(autoPortfolio)).contains("picture").doesNotContain("width=\"100%\"");
    BadgeRecord repo =
        new BadgeRecord(
            2L,
            "r",
            1L,
            null,
            null,
            BadgeType.REPOSITORY,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    assertThat(slash.markdown(repo)).contains("Repository stats");
    BadgeRecord views =
        new BadgeRecord(
            3L,
            "v",
            1L,
            null,
            null,
            BadgeType.VIEW_COUNTER,
            BadgeTheme.DARK,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    assertThat(slash.markdown(views)).contains("Profile views");
  }
}
