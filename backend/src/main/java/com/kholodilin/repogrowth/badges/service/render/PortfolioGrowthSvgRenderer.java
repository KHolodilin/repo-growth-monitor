package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Portfolio growth SVG (width 360). Exactly two section edge dividers: after summary and after
 * chart. No divider between title/owner and summary.
 */
@Component
public class PortfolioGrowthSvgRenderer implements SvgBadgeRenderer {
  private static final int WIDTH = 360;
  private static final int PAD = 16;
  private static final int CHART_X = 40;
  private static final int CHART_W = 304;
  private static final int CHART_H = 110;
  private static final int FOOTER = 28;
  private static final int RX = 10;
  private static final String FONT = "Segoe UI,Helvetica,Arial,sans-serif";
  private static final String GRID = "#d0d7de";
  private static final String GRID_DARK = "#30363d";

  @Override
  public BadgeType type() {
    return BadgeType.PORTFOLIO_GROWTH;
  }

  @Override
  public String render(BadgeRenderModel model) {
    if (!(model instanceof PortfolioGrowthModel chart)) {
      throw new IllegalArgumentException("PortfolioGrowthModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(chart.theme());
    boolean gains = chart.mode() == PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY;
    boolean hasOwner =
        chart.showOwner() && chart.ownerLogin() != null && !chart.ownerLogin().isBlank();

    int y = 26;
    int titleY = y;
    y += 18;
    int metaY = y;
    y += 22;
    int summaryY = y;
    y += 28;
    int firstDividerY = y;
    y += 14;
    int plotCaptionY = y;
    boolean showPlotCaption = chart.plotCaption() != null && !chart.plotCaption().isBlank();
    if (showPlotCaption) {
      y += 14;
    }
    int chartTop = y;
    y += CHART_H + 18;
    int secondDividerY = y;
    y += FOOTER;
    int height = y;

    StringBuilder svg = new StringBuilder();
    svg.append(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"")
        .append(WIDTH)
        .append("\" height=\"")
        .append(height)
        .append("\" viewBox=\"0 0 ")
        .append(WIDTH)
        .append(' ')
        .append(height)
        .append("\">");
    svg.append("<rect x=\"0.5\" y=\"0.5\" width=\"")
        .append(WIDTH - 1)
        .append("\" height=\"")
        .append(height - 1)
        .append("\" rx=\"")
        .append(RX)
        .append("\" fill=\"")
        .append(colors.background())
        .append("\" stroke=\"")
        .append(colors.border())
        .append("\"/>");

    svg.append(text(PAD, titleY, 15, "700", colors.title(), chart.title()));
    svg.append(metaLine(chart, hasOwner, colors, metaY));
    svg.append(summary(chart, gains, colors, summaryY));

    svg.append(BadgeSvgDividers.edge(firstDividerY, colors, WIDTH));

    if (showPlotCaption) {
      svg.append(text(PAD, plotCaptionY, 11, null, colors.muted(), chart.plotCaption()));
    }

    svg.append(grid(chartTop, colors));
    svg.append(yAxis(chart, colors, chartTop));
    if (chart.points().isEmpty()) {
      svg.append(
          text(CHART_X + 8, chartTop + CHART_H / 2, 12, null, colors.muted(), "No history yet"));
    } else if (gains) {
      svg.append(bars(chart.points(), colors, chartTop));
    } else {
      String path = SparklinePath.stepPath(chart.points(), CHART_W, CHART_H);
      svg.append("<path d=\"")
          .append(path)
          .append("\" fill=\"none\" stroke=\"")
          .append(colors.barGreen())
          .append("\" stroke-width=\"2\" transform=\"translate(")
          .append(CHART_X)
          .append(',')
          .append(chartTop)
          .append(")\"/>");
    }
    svg.append(xAxis(chart, colors, chartTop + CHART_H + 12));

    svg.append(BadgeSvgDividers.edge(secondDividerY, colors, WIDTH));
    int footerY = height - 10;
    if (chart.dataDate() != null && !chart.dataDate().isBlank()) {
      svg.append(text(PAD, footerY, 11, null, colors.muted(), chart.dataDate()));
    }
    svg.append(
        BadgeBrandLinks.footerLink(chart.brandHref(), WIDTH - PAD, footerY, colors.accent(), FONT));
    svg.append("</svg>");
    return svg.toString();
  }

  private static String metaLine(
      PortfolioGrowthModel chart, boolean hasOwner, BadgeThemeColors colors, int y) {
    StringBuilder sb = new StringBuilder();
    int x = PAD;
    if (hasOwner) {
      sb.append(text(x, y, 12, "600", colors.accent(), chart.ownerLogin()));
      x += estimate(chart.ownerLogin(), 12) + 6;
      sb.append(text(x, y, 12, null, colors.muted(), "·"));
      x += 10;
    }
    String period = chart.periodLabel() == null ? "" : chart.periodLabel();
    if (!period.isBlank()) {
      sb.append(text(x, y, 12, null, colors.muted(), period));
      x += estimate(period, 12) + 6;
    }
    if (chart.rangeLabel() != null && !chart.rangeLabel().isBlank()) {
      sb.append(text(x, y, 12, null, colors.muted(), "·"));
      x += 10;
      sb.append(text(x, y, 12, null, colors.muted(), chart.rangeLabel()));
    }
    return sb.toString();
  }

  private static String summary(
      PortfolioGrowthModel chart, boolean gains, BadgeThemeColors colors, int y) {
    StringBuilder sb = new StringBuilder();
    if (gains) {
      String primary = chart.gained() == null ? "—" : NumberFormat.formatChange(chart.gained());
      String primaryFill =
          chart.gained() == null
              ? colors.muted()
              : chart.gained() > 0
                  ? colors.changePositive()
                  : chart.gained() < 0 ? colors.changeNegative() : colors.muted();
      sb.append(text(PAD, y, 24, "700", primaryFill, primary));
      int x = PAD + estimate(primary, 24) + 8;
      sb.append(text(x, y, 12, null, colors.muted(), "net stars"));
      x += estimate("net stars", 12) + 16;
      String secondary = chart.total() == null ? "—" : NumberFormat.formatExact(chart.total());
      sb.append(text(x, y, 14, "700", colors.value(), secondary));
      x += estimate(secondary, 14) + 6;
      sb.append(text(x, y, 12, null, colors.muted(), "total stars"));
    } else {
      String primary = chart.total() == null ? "—" : NumberFormat.formatExact(chart.total());
      sb.append(text(PAD, y, 24, "700", colors.value(), primary));
      int x = PAD + estimate(primary, 24) + 8;
      sb.append(text(x, y, 12, null, colors.muted(), "total stars"));
      x += estimate("total stars", 12) + 16;
      String secondary = chart.gained() == null ? "—" : NumberFormat.formatChange(chart.gained());
      String secondaryFill =
          chart.gained() == null
              ? colors.muted()
              : chart.gained() > 0
                  ? colors.changePositive()
                  : chart.gained() < 0 ? colors.changeNegative() : colors.muted();
      sb.append(text(x, y, 14, "700", secondaryFill, secondary));
      x += estimate(secondary, 14) + 6;
      sb.append(text(x, y, 12, null, colors.muted(), "net change"));
    }
    return sb.toString();
  }

  private static String grid(int chartTop, BadgeThemeColors colors) {
    String stroke = colors.isDark() ? GRID_DARK : GRID;
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i <= 2; i++) {
      int gy = chartTop + CHART_H * i / 2;
      sb.append(BadgeSvgDividers.horizontal(gy, stroke, 1, CHART_X, CHART_X + CHART_W));
    }
    for (int i = 0; i <= 4; i++) {
      int gx = CHART_X + CHART_W * i / 4;
      sb.append("<line x1=\"")
          .append(gx)
          .append("\" y1=\"")
          .append(chartTop)
          .append("\" x2=\"")
          .append(gx)
          .append("\" y2=\"")
          .append(chartTop + CHART_H)
          .append("\" stroke=\"")
          .append(stroke)
          .append("\" stroke-width=\"1\"/>");
    }
    return sb.toString();
  }

  private static String yAxis(PortfolioGrowthModel chart, BadgeThemeColors colors, int chartTop) {
    List<String> labels = chart.yLabels();
    if (labels.isEmpty()) {
      return "";
    }
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < labels.size(); i++) {
      String label = labels.get(i);
      if (label == null || label.isBlank()) {
        continue;
      }
      int ty =
          chartTop
              + CHART_H
              - (labels.size() == 1 ? CHART_H / 2 : CHART_H * i / (labels.size() - 1));
      sb.append(text(PAD, ty + 4, 10, null, colors.muted(), label));
    }
    return sb.toString();
  }

  private static String xAxis(PortfolioGrowthModel chart, BadgeThemeColors colors, int y) {
    List<String> labels = chart.xLabels();
    List<ChartPoint> points = chart.points();
    if (labels.isEmpty() || points.isEmpty()) {
      return "";
    }
    StringBuilder sb = new StringBuilder();
    int n = Math.min(labels.size(), points.size());
    for (int i = 0; i < n; i++) {
      String label = labels.get(i);
      if (label == null || label.isBlank()) {
        continue;
      }
      double x = n == 1 ? CHART_X + CHART_W / 2.0 : CHART_X + CHART_W * i / (double) (n - 1);
      String anchor = i == 0 ? "start" : i == n - 1 ? "end" : "middle";
      sb.append("<text x=\"")
          .append(String.format(Locale.US, "%.1f", x))
          .append("\" y=\"")
          .append(y)
          .append("\" text-anchor=\"")
          .append(anchor)
          .append("\" font-family=\"")
          .append(FONT)
          .append("\" font-size=\"10\" fill=\"")
          .append(colors.muted())
          .append("\">")
          .append(SvgEscape.text(label))
          .append("</text>");
    }
    return sb.toString();
  }

  private static String bars(List<ChartPoint> points, BadgeThemeColors colors, int chartTop) {
    if (points.isEmpty()) {
      return "";
    }
    long min = points.stream().mapToLong(ChartPoint::value).min().orElse(0L);
    long max = points.stream().mapToLong(ChartPoint::value).max().orElse(0L);
    if (min > 0) {
      min = 0;
    }
    if (max < 0) {
      max = 0;
    }
    double range = Math.max(1.0, (double) max - (double) min);
    double zeroY = chartTop + CHART_H - (0 - min) / range * CHART_H;
    int n = points.size();
    double slot = CHART_W / (double) n;
    double barW = Math.max(1.0, Math.min(10.0, slot * 0.7));
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < n; i++) {
      long value = points.get(i).value();
      if (value == 0L) {
        continue;
      }
      double x = CHART_X + slot * i + (slot - barW) / 2.0;
      double yVal = chartTop + CHART_H - (value - min) / range * CHART_H;
      double top = Math.min(yVal, zeroY);
      double h = Math.max(1.0, Math.abs(yVal - zeroY));
      String fill = value > 0 ? colors.changePositive() : colors.changeNegative();
      sb.append("<rect x=\"")
          .append(String.format(Locale.US, "%.2f", x))
          .append("\" y=\"")
          .append(String.format(Locale.US, "%.2f", top))
          .append("\" width=\"")
          .append(String.format(Locale.US, "%.2f", barW))
          .append("\" height=\"")
          .append(String.format(Locale.US, "%.2f", h))
          .append("\" fill=\"")
          .append(fill)
          .append("\"/>");
    }
    return sb.toString();
  }

  private static int estimate(String text, int fontSize) {
    if (text == null || text.isEmpty()) {
      return 0;
    }
    return Math.max(fontSize, (int) Math.round(text.length() * fontSize * 0.58));
  }

  private static String text(int x, int y, int size, String weight, String fill, String content) {
    StringBuilder sb = new StringBuilder();
    sb.append("<text x=\"")
        .append(x)
        .append("\" y=\"")
        .append(y)
        .append("\" font-family=\"")
        .append(FONT)
        .append("\" font-size=\"")
        .append(size)
        .append('"');
    if (weight != null) {
      sb.append(" font-weight=\"").append(weight).append('"');
    }
    sb.append(" fill=\"")
        .append(fill)
        .append("\">")
        .append(SvgEscape.text(content == null ? "" : content))
        .append("</text>");
    return sb.toString();
  }
}
