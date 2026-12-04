package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;

/** Pure deterministic SVG renderer for one badge family. */
public interface SvgBadgeRenderer {
  BadgeType type();

  String render(BadgeRenderModel model);
}
