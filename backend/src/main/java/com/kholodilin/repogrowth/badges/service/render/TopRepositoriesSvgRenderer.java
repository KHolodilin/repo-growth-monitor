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

/**
 * Appendix A6 Top repositories SVG: 360px ranked list with summary, same-row comparison bars, and
 * footer. Normative Dark card: constructor-normative-top.png.
 */
@Component
public class TopRepositoriesSvgRenderer implements SvgBadgeRenderer {
  private static final int WIDTH = 360;
  private static final int PAD = 16;
  private static final int RX = 11;
  private static final int TITLE_CHARS = 34;

  /** Minimum icon+value column width; grows for wide labels like {@code 7,635}. */
  private static final int VALUE_CLUSTER_MIN = 40;

  private static final int VALUE_ICON_SLOT = 16;
  private static final int VALUE_DIGIT_W = 9;
  private static final int BAR_W = 102;

  /** Comparison strips (Appendix A6): uniform green {@code #3fb950}, height 5px. */
  private static final int BAR_H = 5;

  private static final int BAR_RX = 2;

  private static final int BAR_GAP = 8;
  private static final int ROW_GAP = 8;

  /** Row dividers keep theme border gray. */
  private static final int DIVIDER_STROKE = 1;

  /** First/last section dividers: white on Dark, black on Light. */
  private static final String DIVIDER_STROKE_EDGE_DARK = "#ffffff";

  private static final String DIVIDER_STROKE_EDGE_LIGHT = "#000000";

  private static final String FONT = "Segoe UI,Helvetica,Arial,sans-serif";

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
    boolean bars = top.showComparisonBars();
    int valueCluster = valueClusterWidth(top.items());
    int nameChars = nameChars(bars, valueCluster);

    Layout layout = layout(top, nameChars);
    StringBuilder body = new StringBuilder();
    // Inset by 0.5 so the 1px card stroke (incl. bottom under the footer) stays inside viewBox.
    body.append("<rect x=\"0.5\" y=\"0.5\" width=\"")
        .append(WIDTH - 1)
        .append("\" height=\"")
        .append(layout.height - 1)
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
    int y = titleY + 2;

    if (top.showOwner() && !top.ownerLogin().isBlank()) {
      String ownerLine = top.ownerLogin();
      if (!top.periodLabel().isBlank()) {
        ownerLine += " · " + top.periodLabel();
      }
      body.append(mutedText(ownerLine, PAD, y, 12, colors));
      y += 18;
    }

    if (top.showPortfolioTotal() && top.portfolioTotal() != null) {
      y += 6;
      String totalLabel = "total " + top.rankingMetricLabel().toLowerCase(Locale.ROOT);
      body.append("<text x=\"")
          .append(PAD)
          .append("\" y=\"")
          .append(y + 22)
          .append("\" font-family=\"")
          .append(FONT)
          .append("\" font-size=\"30\" font-weight=\"600\" fill=\"")
          .append(colors.value())
          .append("\">")
          .append(SvgEscape.text(NumberFormat.format(top.portfolioTotal())))
          .append("<tspan font-size=\"14\" font-weight=\"400\" fill=\"")
          .append(colors.muted())
          .append("\"> ")
          .append(SvgEscape.text(totalLabel))
          .append("</tspan></text>");
      body.append(
          mutedText("Across " + top.scopeCount() + " repositories", PAD, y + 42, 12, colors));
      y += 52;
    }

    y += 6;
    body.append(divider(y, edgeDividerStroke(colors), DIVIDER_STROKE));
    y += 16;

    String sectionLabel =
        top.manualSelection()
            ? "Selected repositories"
            : "Top "
                + top.items().size()
                + " by "
                + top.rankingMetricLabel().toLowerCase(Locale.ROOT);
    body.append(sectionText(sectionLabel, PAD, y, colors));
    y += 8;

    int rank = 1;
    for (TopRepoItem item : top.items()) {
      y += ROW_GAP;
      body.append(divider(y, colors.border(), DIVIDER_STROKE));
      y += ROW_GAP;

      int rowTop = y;
      long value = metricValue(item);
      List<String> nameLines = SvgTextWrap.wrap(item.name(), nameChars, 2);
      int nameY = rowTop + 13;

      body.append("<text x=\"")
          .append(PAD)
          .append("\" y=\"")
          .append(nameY)
          .append("\" font-family=\"")
          .append(FONT)
          .append("\" font-size=\"9\" fill=\"")
          .append(colors.border())
          .append("\">")
          .append(SvgEscape.text(String.valueOf(rank)))
          .append("</text>");

      BadgeMetric iconMetric = metricForLabel(item.selectedMetricLabel());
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
      for (String nameLine : nameLines) {
        body.append("<text x=\"")
            .append(PAD)
            .append("\" y=\"")
            .append(nameY)
            .append("\" font-family=\"")
            .append(FONT)
            .append("\" font-size=\"13\" font-weight=\"600\" fill=\"")
            .append(colors.accent())
            .append("\">")
            .append(SvgEscape.text(nameLine))
            .append("</text>");
        nameY += 15;
      }
      body.append("</a>");

      int barX = WIDTH - PAD - (bars ? BAR_W : 0);
      int valueX = bars ? barX - BAR_GAP - valueCluster : WIDTH - PAD - valueCluster;
      body.append(MetricIconPaths.icon(iconMetric, colors.value(), valueX, rowTop + 1, 12));
      String valueLabel =
          item.selectedMetricValue() == null
              ? "—"
              : NumberFormat.format(item.selectedMetricValue());
      body.append(valueText(valueLabel, valueX + VALUE_ICON_SLOT, rowTop + 13, 14, colors));

      if (bars) {
        // Keep strip centered on the value/icon cluster (~rowTop+9.5).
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
            .append(trackColor(colors))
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

      y = rowTop + Math.max(20, nameLines.size() * 15 + 4);
      rank++;
    }

    y += ROW_GAP;
    body.append(divider(y, edgeDividerStroke(colors), DIVIDER_STROKE));
    y += 16;
    body.append(mutedText(top.dataDate(), PAD, y, 11, colors));
    body.append(BadgeBrandLinks.footerLink(top.brandHref(), WIDTH - PAD, y, colors.muted(), FONT));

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

  private static Layout layout(TopRepositoriesModel top, int nameChars) {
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

  private record Layout(List<String> titleLines, int height) {}

  private static int nameChars(boolean bars, int valueCluster) {
    int rightReserve = bars ? BAR_W + BAR_GAP + valueCluster : valueCluster;
    int available = WIDTH - PAD * 2 - rightReserve - 4;
    return Math.max(18, available / 6);
  }

  /** Icon + digits column wide enough that comparison bars start after the value text. */
  private static int valueClusterWidth(List<TopRepoItem> items) {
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

  private static String trackColor(BadgeThemeColors colors) {
    return colors.background().equalsIgnoreCase("#0d1117") ? "#21262d" : "#eaeef2";
  }

  /** Dark: white edge dividers; Light: black. */
  private static String edgeDividerStroke(BadgeThemeColors colors) {
    return colors.background().equalsIgnoreCase("#0d1117")
        ? DIVIDER_STROKE_EDGE_DARK
        : DIVIDER_STROKE_EDGE_LIGHT;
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

  private static String divider(int y, String stroke, int strokeWidth) {
    return "<line x1=\""
        + PAD
        + "\" y1=\""
        + y
        + "\" x2=\""
        + (WIDTH - PAD)
        + "\" y2=\""
        + y
        + "\" stroke=\""
        + stroke
        + "\" stroke-width=\""
        + strokeWidth
        + "\"/>";
  }

  private static String titleText(String text, int x, int y, BadgeThemeColors colors) {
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

  private static String sectionText(String text, int x, int y, BadgeThemeColors colors) {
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

  private static String mutedText(String text, int x, int y, int size, BadgeThemeColors colors) {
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

  private static String valueText(String text, int x, int y, int size, BadgeThemeColors colors) {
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
