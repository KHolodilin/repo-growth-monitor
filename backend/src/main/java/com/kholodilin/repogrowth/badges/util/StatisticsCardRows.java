package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.service.render.StatisticsCardLayout;
import com.kholodilin.repogrowth.badges.service.render.BadgeSvgDividers;
import com.kholodilin.repogrowth.badges.service.render.BadgeSvgPrimitives;
import com.kholodilin.repogrowth.badges.service.render.MetricIconPaths;
import com.kholodilin.repogrowth.badges.service.render.SparklinePath;

/** Metric table rows for statistics card SVG badges. */
public final class StatisticsCardRows {
  private StatisticsCardRows() {}

  public static void append(
      StringBuilder svg,
      StatisticsCardModel card,
      BadgeThemeColors colors,
      StatisticsCardLayout.Positions layout) {
    appendColumnHeaders(svg, card, colors, layout);
    int rowY = layout.tableTop();
    for (int i = 0; i < card.metrics().size(); i++) {
      if (i > 0) {
        svg.append(
            BadgeSvgDividers.horizontal(
                rowY,
                colors.border(),
                BadgeSvgDividers.STROKE,
                StatisticsCardLayout.PAD,
                StatisticsCardLayout.WIDTH - StatisticsCardLayout.PAD));
      }
      appendRow(svg, card, colors, layout, card.metrics().get(i), rowY);
      rowY += StatisticsCardLayout.ROW;
    }
  }

  private static void appendColumnHeaders(
      StringBuilder svg,
      StatisticsCardModel card,
      BadgeThemeColors colors,
      StatisticsCardLayout.Positions layout) {
    int colY = layout.headerDividerY() + 8 + 12;
    svg.append(
        BadgeSvgPrimitives.text(
            StatisticsCardLayout.PAD, colY, 11, null, colors.muted(), "Metric"));
    svg.append(
        BadgeSvgPrimitives.endText(
            layout.columns().totalRight(), colY, 11, null, colors.muted(), "Total"));
    if (card.showChange()) {
      svg.append(
          BadgeSvgPrimitives.endText(
              layout.columns().changeRight(),
              colY,
              11,
              null,
              colors.muted(),
              changeHeader(card.periodWire())));
    }
    if (card.showMiniCharts()) {
      svg.append(
          BadgeSvgPrimitives.endText(
              layout.columns().sparkRight(), colY, 11, null, colors.muted(), "Trend"));
    }
  }

  private static void appendRow(
      StringBuilder svg,
      StatisticsCardModel card,
      BadgeThemeColors colors,
      StatisticsCardLayout.Positions layout,
      MetricLine line,
      int rowY) {
    int baseline = rowY + 24;
    svg.append(
        MetricIconPaths.icon(
            line.metric(),
            colors.barGreen(),
            StatisticsCardLayout.PAD,
            rowY + 12,
            StatisticsCardLayout.ICON));
    svg.append(
        BadgeSvgPrimitives.text(
            layout.columns().metricLabelX(), baseline, 13, "600", colors.value(), line.label()));
    String valueText =
        line.valueMissing() || line.value() == null ? "—" : NumberFormat.formatExact(line.value());
    svg.append(
        BadgeSvgPrimitives.endText(
            layout.columns().totalRight(), baseline, 14, "700", colors.value(), valueText));
    if (card.showChange()) {
      appendChange(svg, line, colors, layout.columns().changeRight(), baseline);
    }
    if (card.showMiniCharts() && !line.sparkline().isEmpty()) {
      appendSpark(svg, line, colors, layout.columns().sparkRight(), rowY);
    }
  }

  private static void appendChange(
      StringBuilder svg, MetricLine line, BadgeThemeColors colors, int changeRight, int baseline) {
    String changeText;
    String changeFill;
    if (line.changePercent() == null) {
      changeText = "—";
      changeFill = colors.muted();
    } else {
      changeText = NumberFormat.formatPercentChange(line.changePercent());
      changeFill = changeFill(line.changePercent(), colors);
    }
    svg.append(
        BadgeSvgPrimitives.endText(changeRight, baseline, 13, "600", changeFill, changeText));
  }

  private static void appendSpark(
      StringBuilder svg, MetricLine line, BadgeThemeColors colors, int sparkRight, int rowY) {
    String path =
        SparklinePath.path(
            line.sparkline(), StatisticsCardLayout.SPARK_W, StatisticsCardLayout.SPARK_H);
    double sparkX = sparkRight - StatisticsCardLayout.SPARK_W;
    double sparkY = rowY + (StatisticsCardLayout.ROW - StatisticsCardLayout.SPARK_H) / 2.0;
    svg.append("<path d=\"")
        .append(path)
        .append("\" fill=\"none\" stroke=\"")
        .append(colors.barGreen())
        .append(
            "\" stroke-width=\"2\" stroke-linejoin=\"round\" stroke-linecap=\"round\" transform=\"translate(")
        .append(sparkX)
        .append(',')
        .append(sparkY)
        .append(")\"/>");
  }

  private static String changeHeader(String periodWire) {
    if (periodWire == null || periodWire.isBlank()) {
      return "vs prev.";
    }
    return "vs prev. " + periodWire;
  }

  private static String changeFill(Double percent, BadgeThemeColors colors) {
    if (percent == null || percent == 0.0d) {
      return colors.muted();
    }
    return percent > 0.0d ? colors.changePositive() : colors.changeNegative();
  }
}
