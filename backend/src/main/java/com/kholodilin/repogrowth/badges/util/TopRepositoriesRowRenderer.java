package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import java.util.List;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.service.render.MetricIconPaths;
import com.kholodilin.repogrowth.badges.service.render.BadgeBrandLinks;

/** Ranked repository rows for Top repositories SVG badges. */
public final class TopRepositoriesRowRenderer {
  private static final int PAD = TopRepositoriesSvgGeometry.PAD;
  private static final int WIDTH = TopRepositoriesSvgGeometry.WIDTH;
  private static final int BAR_W = TopRepositoriesSvgGeometry.BAR_W;
  private static final int BAR_H = TopRepositoriesSvgGeometry.BAR_H;
  private static final int BAR_RX = TopRepositoriesSvgGeometry.BAR_RX;
  private static final int BAR_GAP = TopRepositoriesSvgGeometry.BAR_GAP;
  private static final int VALUE_ICON_SLOT = TopRepositoriesSvgGeometry.VALUE_ICON_SLOT;
  private static final String FONT = TopRepositoriesSvgGeometry.FONT;

  private TopRepositoriesRowRenderer() {}

  public record RowResult(String markup, int nextY) {}

  public static RowResult render(
      TopRepositoriesModel top,
      TopRepoItem item,
      int rank,
      int rowTop,
      boolean bars,
      int valueCluster,
      int nameChars,
      long maxValue,
      BadgeThemeColors colors) {
    StringBuilder body = new StringBuilder();
    long value = TopRepositoriesSvgGeometry.metricValue(item);
    List<String> nameLines = SvgTextWrap.wrap(item.name(), nameChars, 2);
    int nameY = rowTop + 13;

    body.append(rankText(rank, nameY, colors));
    BadgeMetric iconMetric = TopRepositoriesSvgGeometry.metricForLabel(item.selectedMetricLabel());
    appendNameLink(body, top, item, iconMetric, nameLines, nameY, colors);

    int barX = WIDTH - PAD - (bars ? BAR_W : 0);
    int valueX = bars ? barX - BAR_GAP - valueCluster : WIDTH - PAD - valueCluster;
    body.append(MetricIconPaths.icon(iconMetric, colors.value(), valueX, rowTop + 1, 12));
    String valueLabel =
        item.selectedMetricValue() == null ? "—" : NumberFormat.format(item.selectedMetricValue());
    body.append(
        TopRepositoriesSvgGeometry.valueText(
            valueLabel, valueX + VALUE_ICON_SLOT, rowTop + 13, 14, colors));
    if (bars) {
      appendComparisonBar(body, barX, rowTop, maxValue, value, colors);
    }
    int nextY = rowTop + Math.max(20, nameLines.size() * 15 + 4);
    return new RowResult(body.toString(), nextY);
  }

  private static String rankText(int rank, int nameY, BadgeThemeColors colors) {
    return "<text x=\""
        + PAD
        + "\" y=\""
        + nameY
        + "\" font-family=\""
        + FONT
        + "\" font-size=\"9\" fill=\""
        + colors.border()
        + "\">"
        + SvgEscape.text(String.valueOf(rank))
        + "</text>";
  }

  private static void appendNameLink(
      StringBuilder body,
      TopRepositoriesModel top,
      TopRepoItem item,
      BadgeMetric iconMetric,
      List<String> nameLines,
      int nameY,
      BadgeThemeColors colors) {
    String repoHref =
        SvgEscape.attr(
            BadgeBrandLinks.repositoryTabPage(
                BadgeBrandLinks.publicBaseFromOwnerPage(top.brandHref(), top.ownerLogin()),
                top.ownerLogin(),
                item.name(),
                iconMetric));
    body.append("<a href=\"")
        .append(repoHref)
        .append("\" xlink:href=\"")
        .append(repoHref)
        .append("\">");
    int y = nameY;
    for (String nameLine : nameLines) {
      body.append("<text x=\"")
          .append(PAD)
          .append("\" y=\"")
          .append(y)
          .append("\" font-family=\"")
          .append(FONT)
          .append("\" font-size=\"13\" font-weight=\"600\" fill=\"")
          .append(colors.accent())
          .append("\">")
          .append(SvgEscape.text(nameLine))
          .append("</text>");
      y += 15;
    }
    body.append("</a>");
  }

  private static void appendComparisonBar(
      StringBuilder body,
      int barX,
      int rowTop,
      long maxValue,
      long value,
      BadgeThemeColors colors) {
    int barY = rowTop + 9 - BAR_H / 2;
    body.append("<rect x=\"")
        .append(barX)
        .append("\" y=\"")
        .append(barY)
        .append("\" width=\"")
        .append(BAR_W)
        .append("\" height=\"")
        .append(BAR_H)
        .append("\" rx=\"")
        .append(BAR_RX)
        .append("\" fill=\"")
        .append(TopRepositoriesSvgGeometry.trackColor(colors))
        .append("\"/>");
    if (maxValue > 0 && value > 0) {
      int barFill = (int) Math.round(BAR_W * (value / (double) maxValue));
      body.append("<rect x=\"")
          .append(barX)
          .append("\" y=\"")
          .append(barY)
          .append("\" width=\"")
          .append(barFill)
          .append("\" height=\"")
          .append(BAR_H)
          .append("\" rx=\"")
          .append(BAR_RX)
          .append("\" fill=\"")
          .append(colors.barGreen())
          .append("\"/>");
    }
  }
}
