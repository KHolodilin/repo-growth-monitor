package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class SvgBadgeRendererRegistry {
  private final Map<BadgeType, SvgBadgeRenderer> byType = new EnumMap<>(BadgeType.class);

  public SvgBadgeRendererRegistry(List<SvgBadgeRenderer> renderers) {
    for (SvgBadgeRenderer renderer : renderers) {
      byType.put(renderer.type(), renderer);
    }
  }

  public String render(BadgeType type, BadgeRenderModel model) {
    SvgBadgeRenderer renderer = byType.get(type);
    if (renderer == null) {
      throw new IllegalArgumentException("No SVG renderer for " + type);
    }
    return renderer.render(model);
  }
}
