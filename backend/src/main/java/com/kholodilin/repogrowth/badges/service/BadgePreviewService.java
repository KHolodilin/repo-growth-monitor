package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.render.SvgBadgeRendererRegistry;
import com.kholodilin.repogrowth.common.model.period.Period;
import org.springframework.stereotype.Service;

@Service
public class BadgePreviewService {
  private final BadgeConfigValidator validator;
  private final BadgeMetricsSnapshotService snapshots;
  private final BadgeRenderModelFactory models;
  private final SvgBadgeRendererRegistry renderers;

  public BadgePreviewService(
      BadgeConfigValidator validator,
      BadgeMetricsSnapshotService snapshots,
      BadgeRenderModelFactory models,
      SvgBadgeRendererRegistry renderers) {
    this.validator = validator;
    this.snapshots = snapshots;
    this.models = models;
    this.renderers = renderers;
  }

  public PreviewResult preview(
      long ownerId,
      BadgeType type,
      BadgeTheme theme,
      Period period,
      Long repositoryId,
      BadgeConfig config,
      boolean publicProjection) {
    validator.validate(type, config, ownerId, repositoryId, period);
    BadgeMetricsSnapshot snapshot =
        snapshots.build(type, config, theme, period, ownerId, repositoryId, 0L, publicProjection);
    String svg = renderers.render(type, models.from(snapshot));
    return new PreviewResult(svg, snapshot.publicProjection());
  }

  public record PreviewResult(String svg, boolean publicProjection) {}
}
