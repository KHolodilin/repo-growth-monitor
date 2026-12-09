package com.kholodilin.repogrowth.badges.util.render;

import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;

/** Vertical layout coordinates for portfolio growth SVG cards. */
public final class PortfolioGrowthLayout {
  public static final int WIDTH = 360;
  public static final int PAD = 16;
  public static final int CHART_X = 40;
  public static final int CHART_W = 304;
  public static final int CHART_H = 110;
  public static final int FOOTER = 28;
  public static final int RX = 10;

  private PortfolioGrowthLayout() {}

  public record Positions(
      int titleY,
      int ownerY,
      boolean hasOwner,
      int summaryY,
      int firstDividerY,
      int plotCaptionY,
      boolean showPlotCaption,
      int chartTop,
      int secondDividerY,
      int height) {}

  public static Positions measure(PortfolioGrowthModel chart) {
    boolean hasOwner =
        chart.showOwner() && chart.ownerLogin() != null && !chart.ownerLogin().isBlank();
    int y = 26;
    int titleY = y;
    int ownerY = -1;
    if (hasOwner) {
      y += 18;
      ownerY = y;
      y += 22;
    } else {
      y += 28;
    }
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
    return new Positions(
        titleY,
        ownerY,
        hasOwner,
        summaryY,
        firstDividerY,
        plotCaptionY,
        showPlotCaption,
        chartTop,
        secondDividerY,
        y);
  }
}
