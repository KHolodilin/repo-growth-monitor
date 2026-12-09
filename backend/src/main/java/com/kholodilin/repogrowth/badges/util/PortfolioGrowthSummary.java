package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import java.util.Locale;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.service.render.BadgeSvgPrimitives;

/** Summary row markup for portfolio growth badges. */
public final class PortfolioGrowthSummary {
  private static final int PAD = 16;

  private PortfolioGrowthSummary() {}

  public static String render(PortfolioGrowthModel chart, boolean gains, BadgeThemeColors colors, int y) {
    String unit = metricUnit(chart);
    if (gains) {
      return gainsSummary(chart, colors, y, unit);
    }
    return totalSummary(chart, colors, y, unit);
  }

  private static String gainsSummary(
      PortfolioGrowthModel chart, BadgeThemeColors colors, int y, String unit) {
    StringBuilder sb = new StringBuilder();
    String primary = chart.gained() == null ? "—" : NumberFormat.formatChange(chart.gained());
    sb.append(
        BadgeSvgPrimitives.text(PAD, y, 24, "700", changeFill(chart.gained(), colors), primary));
    int x = PAD + estimate(primary, 24) + 8;
    String netLabel = "net " + unit;
    sb.append(BadgeSvgPrimitives.text(x, y, 12, null, colors.muted(), netLabel));
    x += estimate(netLabel, 12) + 16;
    String secondary = chart.total() == null ? "—" : NumberFormat.formatExact(chart.total());
    sb.append(BadgeSvgPrimitives.text(x, y, 14, "700", colors.value(), secondary));
    x += estimate(secondary, 14) + 6;
    sb.append(BadgeSvgPrimitives.text(x, y, 12, null, colors.muted(), "total " + unit));
    return sb.toString();
  }

  private static String totalSummary(
      PortfolioGrowthModel chart, BadgeThemeColors colors, int y, String unit) {
    StringBuilder sb = new StringBuilder();
    String primary = chart.total() == null ? "—" : NumberFormat.formatExact(chart.total());
    sb.append(BadgeSvgPrimitives.text(PAD, y, 24, "700", colors.value(), primary));
    int x = PAD + estimate(primary, 24) + 8;
    String totalLabel = "total " + unit;
    sb.append(BadgeSvgPrimitives.text(x, y, 12, null, colors.muted(), totalLabel));
    x += estimate(totalLabel, 12) + 16;
    String secondary = chart.gained() == null ? "—" : NumberFormat.formatChange(chart.gained());
    sb.append(
        BadgeSvgPrimitives.text(x, y, 14, "700", changeFill(chart.gained(), colors), secondary));
    x += estimate(secondary, 14) + 6;
    sb.append(BadgeSvgPrimitives.text(x, y, 12, null, colors.muted(), "net change"));
    return sb.toString();
  }

  private static String changeFill(Long gained, BadgeThemeColors colors) {
    if (gained == null || gained == 0L) {
      return colors.muted();
    }
    return gained > 0 ? colors.changePositive() : colors.changeNegative();
  }

  private static String metricUnit(PortfolioGrowthModel chart) {
    if (chart.metric() == null) {
      return "stars";
    }
    return chart.metric().label().toLowerCase(Locale.ROOT);
  }

  private static int estimate(String text, int fontSize) {
    if (text == null || text.isEmpty()) {
      return 0;
    }
    return Math.max(fontSize, (int) Math.round(text.length() * fontSize * 0.58));
  }
}
