package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.render.SvgBadgeRendererRegistry;
import com.kholodilin.repogrowth.badges.service.render.TopRepositoriesHtmlRenderer;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BadgePreviewServiceTest {
  @Test
  void previewUsesPipelineWithoutTrackingSideEffects() {
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    BadgeMetricsSnapshotService snapshots = mock(BadgeMetricsSnapshotService.class);
    BadgeRenderModelFactory models = mock(BadgeRenderModelFactory.class);
    SvgBadgeRendererRegistry renderers = mock(SvgBadgeRendererRegistry.class);
    TopRepositoriesHtmlRenderer topHtml = mock(TopRepositoriesHtmlRenderer.class);
    BadgePreviewService service =
        new BadgePreviewService(validator, snapshots, models, renderers, topHtml);

    ViewCounterConfig config = ViewCounterConfig.defaults();
    BadgeMetricsSnapshot snapshot =
        new BadgeMetricsSnapshot(
            BadgeType.VIEW_COUNTER,
            BadgeTheme.LIGHT,
            Period.D30,
            "owner",
            null,
            config,
            Map.of(),
            Map.of(),
            java.util.List.of(),
            null,
            null,
            java.util.List.of(),
            0,
            0L,
            true);
    when(snapshots.build(
            eq(BadgeType.VIEW_COUNTER),
            eq(config),
            eq(BadgeTheme.LIGHT),
            eq(Period.D30),
            eq(1L),
            eq(null),
            eq(0L),
            eq(true)))
        .thenReturn(snapshot);
    when(models.from(snapshot))
        .thenReturn(new ViewCounterModel(BadgeTheme.LIGHT, "Profile views", 0));
    when(renderers.render(eq(BadgeType.VIEW_COUNTER), any())).thenReturn("<svg/>");

    var result =
        service.preview(
            1L, BadgeType.VIEW_COUNTER, BadgeTheme.LIGHT, Period.D30, null, config, true);
    assertThat(result.markup()).isEqualTo("<svg/>");
    assertThat(result.contentType()).isEqualTo("image/svg+xml");
    assertThat(result.publicProjection()).isTrue();
    verify(validator).validate(BadgeType.VIEW_COUNTER, config, 1L, null, Period.D30);
    verifyNoMoreInteractions(validator);
  }

  @Test
  void topRepositoriesPreviewUsesHtmlFragment() {
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    BadgeMetricsSnapshotService snapshots = mock(BadgeMetricsSnapshotService.class);
    BadgeRenderModelFactory models = mock(BadgeRenderModelFactory.class);
    SvgBadgeRendererRegistry renderers = mock(SvgBadgeRendererRegistry.class);
    TopRepositoriesHtmlRenderer topHtml = mock(TopRepositoriesHtmlRenderer.class);
    BadgePreviewService service =
        new BadgePreviewService(validator, snapshots, models, renderers, topHtml);

    TopRepositoriesConfig config = TopRepositoriesConfig.defaults();
    BadgeMetricsSnapshot snapshot =
        new BadgeMetricsSnapshot(
            BadgeType.TOP_REPOSITORIES,
            BadgeTheme.LIGHT,
            Period.D30,
            "owner",
            null,
            config,
            Map.of(),
            Map.of(),
            java.util.List.of(),
            null,
            null,
            java.util.List.of(),
            0,
            0L,
            true);
    var model =
        BadgeTestSupport.topModel(
            BadgeTheme.LIGHT,
            "Top repositories",
            "30d",
            "owner",
            true,
            true,
            false,
            java.util.List.of());
    when(snapshots.build(
            eq(BadgeType.TOP_REPOSITORIES),
            eq(config),
            eq(BadgeTheme.LIGHT),
            eq(Period.D30),
            eq(1L),
            eq(null),
            eq(0L),
            eq(true)))
        .thenReturn(snapshot);
    when(models.from(snapshot)).thenReturn(model);
    when(topHtml.renderFragment(model)).thenReturn("<div data-rgm-top-repos=\"1\"></div>");

    var result =
        service.preview(
            1L, BadgeType.TOP_REPOSITORIES, BadgeTheme.LIGHT, Period.D30, null, config, true);
    assertThat(result.markup()).contains("data-rgm-top-repos");
    assertThat(result.contentType()).isEqualTo("text/html");
    verifyNoMoreInteractions(renderers);
  }
}
