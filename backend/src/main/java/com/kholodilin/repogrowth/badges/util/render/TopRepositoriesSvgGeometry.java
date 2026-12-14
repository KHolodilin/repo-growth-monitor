package com.kholodilin.repogrowth.badges.util.render;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import java.util.List;

/** Shared geometry and text helpers for Top repositories SVG badges. */
public final class TopRepositoriesSvgGeometry {
  public static final int WIDTH = 360;
  public static final int PAD = 16;
  public static final int RX = 11;
  public static final int TITLE_CHARS = 34;
  public static final int VALUE_CLUSTER_MIN = 40;
  public static final int VALUE_ICON_SLOT = 16;
  public static final int VALUE_DIGIT_W = 9;
  public static final int BAR_W = 102;
  public static final int BAR_H = 5;
  public static final int BAR_RX = 2;
  public static final int BAR_GAP = 8;
  public static final int ROW_GAP = 8;
  public static final String FONT = "Segoe UI,Helvetica,Arial,sans-serif";

  private TopRepositoriesSvgGeometry() {}

  public record Layout(List<String> titleLines, int height) {}

  public static Layout layout(TopRepositoriesModel top, int nameChars) {
    List<String> titleLines = SvgTextWrap.wrap(top.title(), TITLE_CHARS, 2);
    int y = PAD + titleLines.size() * 20 + 20;
    if (top.showOwner() && !top.ownerLogin().isBlank()) {
      y += 18;
    }
    if (top.showPortfolioTotal() && top.portfolioTotal() != null) {
      y += 6 + 52;
    }
    y += 6 + 16 + 8;
    for (TopRepoItem item : top.items()) {
      y += ROW_GAP + ROW_GAP;
      List<String> nameLines = SvgTextWrap.wrap(item.name(), nameChars, 2);
      y += Math.max(20, nameLines.size() * 15 + 4);
    }
    y += ROW_GAP + 16 + PAD;
    return new Layout(titleLines, Math.max(y, PAD * 2 + 80));
  }

  public static int nameChars(boolean bars, int valueCluster) {
    int rightReserve = bars ? BAR_W + BAR_GAP + valueCluster : valueCluster;
    int available = WIDTH - PAD * 2 - rightReserve - 4;
    return Math.max(18, available / 6);
  }

  public static int valueClusterWidth(List<TopRepoItem> items) {
    int maxLabel = 1;
    for (TopRepoItem item : items) {
      String label =
          item.selectedMetricValue() == null
              ? "—"
              : NumberFormat.format(item.selectedMetricValue());
      maxLabel = Math.max(maxLabel, label.length());
    }
    return Math.max(VALUE_CLUSTER_MIN, VALUE_ICON_SLOT + maxLabel * VALUE_DIGIT_W);
  }

  public static String trackColor(BadgeThemeColors colors) {
    return colors.background().equalsIgnoreCase("#0d1117") ? "#21262d" : "#eaeef2";
  }

  public static long maxDisplayedValue(List<TopRepoItem> items) {
    long max = 0;
    for (TopRepoItem item : items) {
      max = Math.max(max, metricValue(item));
    }
    return max;
  }

  public static long metricValue(TopRepoItem item) {
    if (item.selectedMetricValue() != null) {
      return item.selectedMetricValue();
    }
    return item.stars();
  }

  public static BadgeMetric metricForLabel(String label) {
    if (label == null || label.isBlank()) {
      return BadgeMetric.STARS;
    }
    return BadgeMetric.tryParse(label).orElse(BadgeMetric.STARS);
  }

  public static String titleText(String text, int x, int y, BadgeThemeColors colors) {
    return "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" font-family=\""
        + FONT
        + "\" font-size=\"16\" font-weight=\"600\" fill=\""
        + colors.title()
        + "\">"
        + SvgEscape.text(text)
        + "</text>";
  }

  public static String sectionText(String text, int x, int y, BadgeThemeColors colors) {
    return "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" font-family=\""
        + FONT
        + "\" font-size=\"12\" font-weight=\"600\" fill=\""
        + colors.title()
        + "\">"
        + SvgEscape.text(text)
        + "</text>";
  }

  public static String mutedText(String text, int x, int y, int size, BadgeThemeColors colors) {
    return "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" font-family=\""
        + FONT
        + "\" font-size=\""
        + size
        + "\" fill=\""
        + colors.muted()
        + "\">"
        + SvgEscape.text(text)
        + "</text>";
  }

  public static String valueText(String text, int x, int y, int size, BadgeThemeColors colors) {
    return "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" font-family=\""
        + FONT
        + "\" font-size=\""
        + size
        + "\" font-weight=\"600\" fill=\""
        + colors.value()
        + "\">"
        + SvgEscape.text(text)
        + "</text>";
  }
}
