package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.render.SvgBadgeRendererRegistry;
import com.kholodilin.repogrowth.common.model.period.Period;
import org.springframework.stereotype.Service;

/**
 * Admin Live preview always returns the same SVG image that README Markdown embeds. Public HTML
 * widgets stay on {@code /widget.html} via {@code BadgeWidgetService}.
 */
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
    BadgeRenderModel model = models.from(snapshot);
    String svg = renderers.render(type, model);
    return new PreviewResult(svg, "image/svg+xml", snapshot.publicProjection());
  }

  public record PreviewResult(String markup, String contentType, boolean publicProjection) {
    /**
     * @deprecated use {@link #markup()} — kept for older call sites that still say svg.
     */
    public String svg() {
      return markup;
    }
  }
}
