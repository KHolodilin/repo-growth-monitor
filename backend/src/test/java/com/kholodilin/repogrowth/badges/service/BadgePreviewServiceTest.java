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
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.render.SvgBadgeRendererRegistry;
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
    BadgePreviewService service = new BadgePreviewService(validator, snapshots, models, renderers);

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
    assertThat(result.svg()).isEqualTo("<svg/>");
    assertThat(result.publicProjection()).isTrue();
    verify(validator).validate(BadgeType.VIEW_COUNTER, config, 1L, null, Period.D30);
    verifyNoMoreInteractions(validator);
  }
}
