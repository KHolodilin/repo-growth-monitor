package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;

/**
 * Shared horizontal dividers for badge card SVGs. Edge dividers (first/last section rules) are thin
 * full-width strokes: white on Dark, black on Light. Inner row rules keep the theme border gray.
 */
public final class BadgeSvgDividers {
  /** Thin stroke for edge and row dividers. */
  public static final int STROKE = 1;

  /** Dark-theme edge divider color. */
  public static final String EDGE_DARK = "#ffffff";

  /** Light-theme edge divider color. */
  public static final String EDGE_LIGHT = "#000000";

  private BadgeSvgDividers() {}

  /** Dark: white; Light: black. */
  public static String edgeStroke(BadgeThemeColors colors) {
    return colors.isDark() ? EDGE_DARK : EDGE_LIGHT;
  }

  /** Full-width theme-aware edge divider at {@code y}. */
  public static String edge(int y, BadgeThemeColors colors, int width) {
    return horizontal(y, edgeStroke(colors), STROKE, 0, width);
  }

  /** Horizontal rule from {@code x1} to {@code x2}. */
  public static String horizontal(int y, String stroke, int strokeWidth, int x1, int x2) {
    return "<line x1=\""
        + x1
        + "\" y1=\""
        + y
        + "\" x2=\""
        + x2
        + "\" y2=\""
        + y
        + "\" stroke=\""
        + stroke
        + "\" stroke-width=\""
        + strokeWidth
        + "\"/>";
  }
}
