package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class TopRepositoriesSvgRenderer implements SvgBadgeRenderer {
  private static final int WIDTH = 360;
  private static final int PAD = 16;
  private static final int RX = 11;
  private static final int VALUE_COL_W = 64;
  private static final int TITLE_CHARS = 34;
  private static final int NAME_CHARS = 32;
  private static final int ROW_GAP = 10;
  private static final int BAR_H = 6;
  private static final int BAR_TRACK_W = WIDTH - PAD * 2 - 28;

  @Override
  public BadgeType type() {
    return BadgeType.TOP_REPOSITORIES;
  }

  @Override
  public String render(BadgeRenderModel model) {
    if (!(model instanceof TopRepositoriesModel top)) {
      throw new IllegalArgumentException("TopRepositoriesModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(top.theme());
    long maxValue = maxDisplayedValue(top.items());

    Layout layout = layout(top);
    StringBuilder body = new StringBuilder();
    body.append("<rect x=\"0.5\" y=\"0.5\" width=\"")
        .append(WIDTH - 1)
        .append("\" height=\"")
        .append(layout.height)
        .append("\" rx=\"")
        .append(RX)
        .append("\" fill=\"")
        .append(colors.background())
        .append("\" stroke=\"")
        .append(colors.border())
        .append("\"/>");

    int titleY = PAD + 18;
    for (String line : layout.titleLines) {
      body.append(titleText(line, PAD, titleY, colors));
      titleY += 20;
    }
    int y = titleY + 4;

    if (top.showOwner() && !top.ownerLogin().isBlank()) {
      String ownerLine = top.ownerLogin();
      if (!top.periodLabel().isBlank()) {
        ownerLine += " · " + top.periodLabel();
      }
      body.append(mutedText(ownerLine, PAD, y, 12, colors));
      y += 20;
    }

    if (top.showPortfolioTotal() && top.portfolioTotal() != null) {
      y += 4;
      body.append(valueText(NumberFormat.format(top.portfolioTotal()), PAD, y + 24, 30, colors));
      body.append(mutedText(top.rankingMetricLabel(), PAD, y + 44, 13, colors));
      body.append(
          mutedText("Across " + top.scopeCount() + " repositories", PAD, y + 60, 12, colors));
      y += 72;
    }

    y += 4;
    body.append(
        "<line x1=\""
            + PAD
            + "\" y1=\""
            + y
            + "\" x2=\""
            + (WIDTH - PAD)
            + "\" y2=\""
            + y
            + "\" stroke=\""
            + colors.border()
            + "\"/>");
    y += 16;

    String sectionLabel =
        top.manualSelection()
            ? "Selected repositories"
            : "Top "
                + top.items().size()
                + " by "
                + top.rankingMetricLabel().toLowerCase(Locale.ROOT);
    body.append(mutedText(sectionLabel, PAD, y, 12, colors));
    y += 22;

    int rank = 1;
    for (TopRepoItem item : top.items()) {
      int rowTop = y;
      long value = metricValue(item);
      body.append(mutedText(String.valueOf(rank), PAD, rowTop + 14, 12, colors));

      List<String> nameLines = SvgTextWrap.wrap(item.name(), NAME_CHARS, 2);
      int nameY = rowTop + 14;
      String githubUrl =
          "https://github.com/"
              + SvgEscape.attr(top.ownerLogin())
              + "/"
              + SvgEscape.attr(item.name());
      body.append("<a href=\"")
          .append(githubUrl)
          .append("\" xlink:href=\"")
          .append(githubUrl)
          .append("\">");
      for (String nameLine : nameLines) {
        body.append(
            "<text x=\""
                + (PAD + 22)
                + "\" y=\""
                + nameY
                + "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"13\" font-weight=\"600\" fill=\""
                + colors.accent()
                + "\">"
                + SvgEscape.text(nameLine)
                + "</text>");
        nameY += 16;
      }
      body.append("</a>");

      int valueX = WIDTH - PAD - VALUE_COL_W;
      BadgeMetric iconMetric = metricForLabel(item.selectedMetricLabel());
      body.append(MetricIconPaths.icon(iconMetric, colors.barGreen(), valueX, rowTop + 2, 12));
      String valueLabel =
          item.selectedMetricValue() == null
              ? "—"
              : NumberFormat.format(item.selectedMetricValue());
      body.append(valueText(valueLabel, valueX + 16, rowTop + 14, 14, colors));

      int barY = rowTop + Math.max(28, nameLines.size() * 16 + 12);
      if (top.showComparisonBars()) {
        body.append(
            "<rect x=\""
                + (PAD + 22)
                + "\" y=\""
                + barY
                + "\" width=\""
                + BAR_TRACK_W
                + "\" height=\""
                + BAR_H
                + "\" rx=\"3\" fill=\""
                + trackColor(colors)
                + "\"/>");
        if (maxValue > 0 && value > 0) {
          int barW = (int) Math.round(BAR_TRACK_W * (value / (double) maxValue));
          body.append(
              "<rect x=\""
                  + (PAD + 22)
                  + "\" y=\""
                  + barY
                  + "\" width=\""
                  + barW
                  + "\" height=\""
                  + BAR_H
                  + "\" rx=\"3\" fill=\""
                  + colors.barGreen()
                  + "\"/>");
        }
        y = barY + BAR_H + ROW_GAP;
      } else {
        y = barY + ROW_GAP;
      }
      rank++;
    }

    y += 8;
    body.append(mutedText(top.dataDate(), PAD, y, 11, colors));
    body.append("<a href=\"https://github.com\" xlink:href=\"https://github.com\">");
    body.append(
        "<text x=\""
            + (WIDTH - PAD)
            + "\" y=\""
            + y
            + "\" text-anchor=\"end\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"11\" fill=\""
            + colors.accent()
            + "\">"
            + SvgEscape.text("Repo Growth Monitor")
            + "</text>");
    body.append("</a>");

    return "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\""
        + WIDTH
        + "\" height=\""
        + layout.height
        + "\" viewBox=\"0 0 "
        + WIDTH
        + " "
        + layout.height
        + "\">"
        + body
        + "</svg>";
  }

  private static Layout layout(TopRepositoriesModel top) {
    List<String> titleLines = SvgTextWrap.wrap(top.title(), TITLE_CHARS, 2);
    int y = PAD + titleLines.size() * 20 + 22;
    if (top.showOwner() && !top.ownerLogin().isBlank()) {
      y += 20;
    }
    if (top.showPortfolioTotal() && top.portfolioTotal() != null) {
      y += 72;
    }
    y += 4 + 16 + 22;
    for (TopRepoItem item : top.items()) {
      List<String> nameLines = SvgTextWrap.wrap(item.name(), NAME_CHARS, 2);
      int barY = y + Math.max(28, nameLines.size() * 16 + 12);
      if (top.showComparisonBars()) {
        y = barY + BAR_H + ROW_GAP;
      } else {
        y = barY + ROW_GAP;
      }
    }
    y += 8 + PAD;
    return new Layout(titleLines, Math.max(y, PAD * 2 + 80));
  }

  private record Layout(List<String> titleLines, int height) {}

  private static String trackColor(BadgeThemeColors colors) {
    return colors.background().equalsIgnoreCase("#0d1117") ? "#21262d" : "#eaeef2";
  }

  private static long maxDisplayedValue(List<TopRepoItem> items) {
    long max = 0;
    for (TopRepoItem item : items) {
      max = Math.max(max, metricValue(item));
    }
    return max;
  }

  private static long metricValue(TopRepoItem item) {
    if (item.selectedMetricValue() != null) {
      return item.selectedMetricValue();
    }
    return item.stars();
  }

  private static BadgeMetric metricForLabel(String label) {
    if (label == null || label.isBlank()) {
      return BadgeMetric.STARS;
    }
    return BadgeMetric.tryParse(label).orElse(BadgeMetric.STARS);
  }

  private static String titleText(String text, int x, int y, BadgeThemeColors colors) {
    return "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"16\" font-weight=\"600\" fill=\""
        + colors.title()
        + "\">"
        + SvgEscape.text(text)
        + "</text>";
  }

  private static String mutedText(String text, int x, int y, int size, BadgeThemeColors colors) {
    return "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\""
        + size
        + "\" fill=\""
        + colors.muted()
        + "\">"
        + SvgEscape.text(text)
        + "</text>";
  }

  private static String valueText(String text, int x, int y, int size, BadgeThemeColors colors) {
    return "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\""
        + size
        + "\" font-weight=\"600\" fill=\""
        + colors.value()
        + "\">"
        + SvgEscape.text(text)
        + "</text>";
  }
}
