package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
public class SvgBadgeRendererRegistry {
  private final List<SvgBadgeRenderer> renderers;
  private volatile Map<BadgeType, SvgBadgeRenderer> byType;

  public String render(BadgeType type, BadgeRenderModel model) {
    SvgBadgeRenderer renderer = index().get(type);
    if (renderer == null) {
      throw new IllegalArgumentException("No SVG renderer for " + type);
    }
    return renderer.render(model);
  }

  private Map<BadgeType, SvgBadgeRenderer> index() {
    Map<BadgeType, SvgBadgeRenderer> indexed = byType;
    if (indexed != null) {
      return indexed;
    }
    indexed = new EnumMap<>(BadgeType.class);
    for (SvgBadgeRenderer renderer : renderers) {
      indexed.put(renderer.type(), renderer);
    }
    byType = indexed;
    return indexed;
  }
}
