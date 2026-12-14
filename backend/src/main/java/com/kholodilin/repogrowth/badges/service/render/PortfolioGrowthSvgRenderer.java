package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import com.kholodilin.repogrowth.badges.util.render.BadgeBrandLinks;
import com.kholodilin.repogrowth.badges.util.render.BadgeFooterTexts;
import com.kholodilin.repogrowth.badges.util.render.BadgeSvgDividers;
import com.kholodilin.repogrowth.badges.util.render.BadgeSvgPrimitives;
import com.kholodilin.repogrowth.badges.util.render.PortfolioGrowthLayout;
import com.kholodilin.repogrowth.badges.util.render.PortfolioGrowthSummary;
import com.kholodilin.repogrowth.badges.util.render.SparklinePath;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * Portfolio growth SVG (width 360). Exactly two section edge dividers: after summary and after
 * chart. No divider between title/owner and summary.
 */
@Service
public class PortfolioGrowthSvgRenderer implements SvgBadgeRenderer {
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
    PortfolioGrowthLayout.Positions layout = PortfolioGrowthLayout.measure(chart);

    StringBuilder svg = new StringBuilder();
    svg.append(
        BadgeSvgPrimitives.openCard(
            PortfolioGrowthLayout.WIDTH,
            layout.height(),
            PortfolioGrowthLayout.RX,
            colors.background(),
            colors.border()));
    svg.append(
        BadgeSvgPrimitives.text(
            PortfolioGrowthLayout.PAD, layout.titleY(), 15, "700", colors.title(), chart.title()));
    if (layout.hasOwner()) {
      svg.append(
          BadgeSvgPrimitives.text(
              PortfolioGrowthLayout.PAD,
              layout.ownerY(),
              12,
              "600",
              colors.accent(),
              chart.ownerLogin()));
    }
    svg.append(PortfolioGrowthSummary.render(chart, gains, colors, layout.summaryY()));
    svg.append(BadgeSvgDividers.edge(layout.firstDividerY(), colors, PortfolioGrowthLayout.WIDTH));
    if (layout.showPlotCaption()) {
      svg.append(
          BadgeSvgPrimitives.text(
              PortfolioGrowthLayout.PAD,
              layout.plotCaptionY(),
              11,
              null,
              colors.muted(),
              chart.plotCaption()));
    }
    svg.append(grid(layout.chartTop(), colors));
    svg.append(yAxis(chart, colors, layout.chartTop()));
    svg.append(plot(chart, gains, colors, layout.chartTop()));
    svg.append(xAxis(chart, colors, layout.chartTop() + PortfolioGrowthLayout.CHART_H + 12));
    svg.append(BadgeSvgDividers.edge(layout.secondDividerY(), colors, PortfolioGrowthLayout.WIDTH));
    appendFooter(svg, chart, colors, layout.height());
    svg.append("</svg>");
    return svg.toString();
  }

  private static String plot(
      PortfolioGrowthModel chart, boolean gains, BadgeThemeColors colors, int chartTop) {
    if (chart.points().isEmpty()) {
      return BadgeSvgPrimitives.text(
          PortfolioGrowthLayout.CHART_X + 8,
          chartTop + PortfolioGrowthLayout.CHART_H / 2,
          12,
          null,
          colors.muted(),
          "No history yet");
    }
    if (gains) {
      return bars(chart.points(), colors, chartTop);
    }
    String path =
        SparklinePath.stepPath(
            chart.points(), PortfolioGrowthLayout.CHART_W, PortfolioGrowthLayout.CHART_H);
    return "<path d=\""
        + path
        + "\" fill=\"none\" stroke=\""
        + colors.barGreen()
        + "\" stroke-width=\"2\" transform=\"translate("
        + PortfolioGrowthLayout.CHART_X
        + ','
        + chartTop
        + ")\"/>";
  }

  private static void appendFooter(
      StringBuilder svg, PortfolioGrowthModel chart, BadgeThemeColors colors, int height) {
    int footerY = height - 10;
    String footerLeft = BadgeFooterTexts.left(chart.periodLabel(), chart.dataDate());
    if (!footerLeft.isEmpty()) {
      svg.append(
          BadgeSvgPrimitives.text(
              PortfolioGrowthLayout.PAD, footerY, 11, null, colors.muted(), footerLeft));
    }
    svg.append(
        BadgeBrandLinks.footerLink(
            chart.brandHref(),
            PortfolioGrowthLayout.WIDTH - PortfolioGrowthLayout.PAD,
            footerY,
            colors.accent(),
            BadgeSvgPrimitives.FONT));
  }

  private static String grid(int chartTop, BadgeThemeColors colors) {
    String stroke = colors.isDark() ? GRID_DARK : GRID;
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i <= 2; i++) {
      int gy = chartTop + PortfolioGrowthLayout.CHART_H * i / 2;
      sb.append(
          BadgeSvgDividers.horizontal(
              gy,
              stroke,
              1,
              PortfolioGrowthLayout.CHART_X,
              PortfolioGrowthLayout.CHART_X + PortfolioGrowthLayout.CHART_W));
    }
    for (int i = 0; i <= 4; i++) {
      int gx = PortfolioGrowthLayout.CHART_X + PortfolioGrowthLayout.CHART_W * i / 4;
      sb.append("<line x1=\"")
          .append(gx)
          .append("\" y1=\"")
          .append(chartTop)
          .append("\" x2=\"")
          .append(gx)
          .append("\" y2=\"")
          .append(chartTop + PortfolioGrowthLayout.CHART_H)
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
              + PortfolioGrowthLayout.CHART_H
              - (labels.size() == 1
                  ? PortfolioGrowthLayout.CHART_H / 2
                  : PortfolioGrowthLayout.CHART_H * i / (labels.size() - 1));
      sb.append(
          BadgeSvgPrimitives.text(
              PortfolioGrowthLayout.PAD, ty + 4, 10, null, colors.muted(), label));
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
      double x =
          n == 1
              ? PortfolioGrowthLayout.CHART_X + PortfolioGrowthLayout.CHART_W / 2.0
              : PortfolioGrowthLayout.CHART_X
                  + PortfolioGrowthLayout.CHART_W * i / (double) (n - 1);
      String anchor = i == 0 ? "start" : i == n - 1 ? "end" : "middle";
      sb.append("<text x=\"")
          .append(String.format(Locale.US, "%.1f", x))
          .append("\" y=\"")
          .append(y)
          .append("\" text-anchor=\"")
          .append(anchor)
          .append("\" font-family=\"")
          .append(BadgeSvgPrimitives.FONT)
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
    double zeroY =
        chartTop
            + PortfolioGrowthLayout.CHART_H
            - (0 - min) / range * PortfolioGrowthLayout.CHART_H;
    int n = points.size();
    double slot = PortfolioGrowthLayout.CHART_W / (double) n;
    double barW = Math.max(1.0, Math.min(10.0, slot * 0.7));
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < n; i++) {
      long value = points.get(i).value();
      if (value == 0L) {
        continue;
      }
      double x = PortfolioGrowthLayout.CHART_X + slot * i + (slot - barW) / 2.0;
      double yVal =
          chartTop
              + PortfolioGrowthLayout.CHART_H
              - (value - min) / range * PortfolioGrowthLayout.CHART_H;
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
}
