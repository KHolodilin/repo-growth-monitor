package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeSvgCacheKey;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.CachedSvg;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.render.SvgBadgeRendererRegistry;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeLoadTracker;
import com.kholodilin.repogrowth.common.api.ApiException;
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

class BadgeImageServiceTest {
  @Test
  void unpublishedLooksLikeMissingAndHeadPathCanSkipTracking() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    BadgeMetricsSnapshotService snapshots = mock(BadgeMetricsSnapshotService.class);
    BadgeRenderModelFactory models = mock(BadgeRenderModelFactory.class);
    SvgBadgeRendererRegistry renderers = mock(SvgBadgeRendererRegistry.class);
    BadgeLoadTracker tracker = mock(BadgeLoadTracker.class);
    LoadingCache<BadgeSvgCacheKey, CachedSvg> cache =
        Caffeine.newBuilder()
            .build(key -> {
              throw new IllegalStateException("loader");
            });
    Bucket bucket =
        Bucket.builder()
            .addLimit(
                Bandwidth.builder().capacity(10).refillGreedy(10, Duration.ofMinutes(1)).build())
            .build();
    BadgeImageService service =
        new BadgeImageService(
            badges,
            codec,
            validator,
            snapshots,
            models,
            renderers,
            tracker,
            cache,
            bucket,
            new AtomicLong(1),
            new BadgesSettings(null, 10, Duration.ofMinutes(1), 10_000, 30));

    when(badges.findByPublicId("missing")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.image("missing", null, null, true))
        .isInstanceOf(ApiException.class);

    BadgeRecord unpublished =
        new BadgeRecord(
            1L,
            "u1",
            1L,
            null,
            null,
            BadgeType.VIEW_COUNTER,
            BadgeTheme.LIGHT,
            Period.D30,
            codec.write(ViewCounterConfig.defaults()),
            false,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("u1")).thenReturn(Optional.of(unpublished));
    assertThatThrownBy(() -> service.image("u1", null, null, true))
        .isInstanceOf(ApiException.class);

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
    when(validator.requirePeriod("30d")).thenReturn(Period.D30);
    BadgeMetricsSnapshot snapshot =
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
            true);
    when(snapshots.build(any(), any(), any(), any(), anyLong(), any(), anyLong(), eq(true)))
        .thenReturn(snapshot);
    when(models.from(snapshot))
        .thenReturn(new ViewCounterModel(BadgeTheme.LIGHT, "Profile views", 4));
    when(renderers.render(eq(BadgeType.VIEW_COUNTER), any())).thenReturn("<svg>ok</svg>");

    assertThat(service.image("p1", null, null, false).svg()).contains("ok");
    verify(tracker, never()).track(anyLong());
    assertThat(service.image("p1", null, null, true).svg()).contains("ok");
    verify(tracker).track(2L);
  }
}
