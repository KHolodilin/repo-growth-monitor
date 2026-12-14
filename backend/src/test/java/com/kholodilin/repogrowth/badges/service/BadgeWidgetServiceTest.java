package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgeRateLimitedException;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.render.TopRepositoriesHtmlRenderer;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeLoadTracker;
import com.kholodilin.repogrowth.badges.util.BadgeConfigCodec;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BadgeWidgetServiceTest {
  BadgeJdbcRepository badges;
  BadgeConfigCodec codec;
  BadgeConfigValidator validator;
  BadgeMetricsSnapshotService snapshots;
  BadgeRenderModelFactory models;
  TopRepositoriesHtmlRenderer htmlRenderer;
  BadgeLoadTracker loadTracker;
  BadgeWidgetService service;

  @BeforeEach
  void setUp() {
    badges = mock(BadgeJdbcRepository.class);
    codec = new BadgeConfigCodec(JsonMapper.builder().build());
    validator = mock(BadgeConfigValidator.class);
    snapshots = mock(BadgeMetricsSnapshotService.class);
    models = mock(BadgeRenderModelFactory.class);
    htmlRenderer = mock(TopRepositoriesHtmlRenderer.class);
    loadTracker = mock(BadgeLoadTracker.class);
    Bucket bucket =
        Bucket.builder()
            .addLimit(
                Bandwidth.builder().capacity(10).refillGreedy(10, Duration.ofMinutes(1)).build())
            .build();
    service =
        new BadgeWidgetService(
            new BadgePublicRenderDependencies(
                badges, codec, validator, snapshots, models, loadTracker, bucket),
            htmlRenderer);
  }

  @Test
  void servesPublishedTopWidgetWithOverridesAndSurvivesTrackingFailure() {
    TopRepositoriesConfig config = TopRepositoriesConfig.defaults();
    BadgeRecord badge = topBadge(codec.write(config), true);
    when(badges.findByPublicId("pub")).thenReturn(Optional.of(badge));
    BadgeMetricsSnapshot snapshot = mock(BadgeMetricsSnapshot.class);
    when(snapshots.build(
            eq(BadgeType.TOP_REPOSITORIES),
            any(),
            eq(BadgeTheme.DARK),
            eq(Period.D7),
            eq(1L),
            eq(null),
            eq(0L),
            eq(true)))
        .thenReturn(snapshot);
    TopRepositoriesModel top =
        BadgeTestSupport.topModel(
            BadgeTheme.DARK, "Top repositories", "7d", "acme", true, true, false, List.of());
    when(models.from(snapshot)).thenReturn(top);
    when(htmlRenderer.renderDocument(top)).thenReturn("<html>widget</html>");
    doThrow(new RuntimeException("analytics")).when(loadTracker).track(9L);

    BadgeWidgetService.WidgetResult result =
        service.widget("pub", BadgeTheme.DARK, Period.D7, true);

    assertThat(result.html()).isEqualTo("<html>widget</html>");
    assertThat(result.etag()).startsWith("\"").endsWith("\"");
    verify(validator).requireTheme("DARK");
    verify(validator).requirePeriod("7d");
    verify(loadTracker).track(9L);
  }

  @Test
  void usesStoredThemeAndPeriodWhenOverridesAbsentAndCanSkipTracking() {
    TopRepositoriesConfig config = TopRepositoriesConfig.defaults();
    BadgeRecord badge = topBadge(codec.write(config), true);
    when(badges.findByPublicId("pub")).thenReturn(Optional.of(badge));
    BadgeMetricsSnapshot snapshot = mock(BadgeMetricsSnapshot.class);
    when(snapshots.build(any(), any(), any(), any(), anyLong(), any(), anyLong(), anyBoolean()))
        .thenReturn(snapshot);
    TopRepositoriesModel top =
        BadgeTestSupport.topModel(
            BadgeTheme.LIGHT, "Top repositories", "30d", "acme", false, false, false, List.of());
    when(models.from(snapshot)).thenReturn(top);
    when(htmlRenderer.renderDocument(top)).thenReturn("<html/>");

    BadgeWidgetService.WidgetResult result = service.widget("pub", null, null, false);

    assertThat(result.html()).isEqualTo("<html/>");
    verify(validator).requireTheme("LIGHT");
    verify(validator).requirePeriod("30d");
    verify(loadTracker, never()).track(anyLong());
  }

  @Test
  void unpublishedWrongTypeWrongModelAndRateLimitLookLikeMissingOrThrottle() {
    when(badges.findByPublicId("gone")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.widget("gone", null, null, false))
        .isInstanceOf(ApiException.class);

    TopRepositoriesConfig config = TopRepositoriesConfig.defaults();
    BadgeRecord unpublished = topBadge(codec.write(config), false);
    when(badges.findByPublicId("draft")).thenReturn(Optional.of(unpublished));
    assertThatThrownBy(() -> service.widget("draft", null, null, false))
        .isInstanceOf(ApiException.class);

    BadgeRecord profile =
        new BadgeRecord(
            2L,
            "prof",
            1L,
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
    when(badges.findByPublicId("prof")).thenReturn(Optional.of(profile));
    assertThatThrownBy(() -> service.widget("prof", null, null, false))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("HTML widget");

    BadgeRecord badge = topBadge(codec.write(config), true);
    when(badges.findByPublicId("bad-model")).thenReturn(Optional.of(badge));
    BadgeMetricsSnapshot snapshot = mock(BadgeMetricsSnapshot.class);
    when(snapshots.build(any(), any(), any(), any(), anyLong(), any(), anyLong(), anyBoolean()))
        .thenReturn(snapshot);
    when(models.from(snapshot))
        .thenReturn(
            new CompactBadgeModel(
                BadgeType.PROFILE, BadgeTheme.LIGHT, "30d", true, "o", List.of()));
    assertThatThrownBy(() -> service.widget("bad-model", null, null, false))
        .isInstanceOf(ApiException.class);

    Bucket empty =
        Bucket.builder()
            .addLimit(Bandwidth.builder().capacity(1).refillGreedy(1, Duration.ofHours(1)).build())
            .build();
    empty.tryConsume(1);
    BadgeWidgetService throttled =
        new BadgeWidgetService(
            new BadgePublicRenderDependencies(
                badges, codec, validator, snapshots, models, loadTracker, empty),
            htmlRenderer);
    assertThatThrownBy(() -> throttled.widget("pub", null, null, false))
        .isInstanceOf(BadgeRateLimitedException.class);
  }

  private static BadgeRecord topBadge(String configJson, boolean published) {
    return new BadgeRecord(
        9L,
        "pub",
        1L,
        null,
        null,
        BadgeType.TOP_REPOSITORIES,
        BadgeTheme.LIGHT,
        Period.D30,
        configJson,
        published,
        0,
        0,
        0,
        Instant.EPOCH,
        Instant.EPOCH);
  }
}
