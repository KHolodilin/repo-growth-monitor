package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.util.StatisticsCardHeader;

/** Geometry and header text for statistics card SVG badges. */
public final class StatisticsCardLayout {
  public static final int WIDTH = 360;
  public static final int RX = 10;
  public static final int PAD = 16;
  public static final int FOOTER = 30;
  public static final int ROW = 40;
  public static final int COL_HEADER = 22;
  public static final int REPO_CHARS = 44;
  public static final int SPARK_W = 56;
  public static final int SPARK_H = 20;
  public static final int ICON = 16;
  public static final int CHANGE_COL = 58;

  private StatisticsCardLayout() {}

  public record Columns(int sparkRight, int changeRight, int totalRight, int metricLabelX) {}

  public record Positions(
      boolean hasOwner,
      boolean hasRepo,
      String repoText,
      String periodLabel,
      int headerY,
      int ownerY,
      int repoY,
      int headerDividerY,
      int tableTop,
      int height,
      Columns columns) {}

  public static Positions measure(StatisticsCardModel card) {
    StatisticsCardHeader.Info header = StatisticsCardHeader.of(card);
    HeaderY headerY = headerY(header);
    int headerDividerY = headerY.y() + 10;
    int tableTop = headerDividerY + 8 + COL_HEADER;
    int rows = Math.max(1, card.metrics().size());
    int height = tableTop + rows * ROW + 8 + FOOTER;
    return new Positions(
        header.hasOwner(),
        header.hasRepo(),
        header.repoText(),
        header.periodLabel(),
        headerY.headerY(),
        headerY.ownerY(),
        headerY.repoY(),
        headerDividerY,
        tableTop,
        height,
        columns(card));
  }

  private record HeaderY(int headerY, int ownerY, int repoY, int y) {}

  private static HeaderY headerY(StatisticsCardHeader.Info header) {
    int headerY = 26;
    int y = headerY;
    int ownerY = -1;
    int repoY = -1;
    if (header.hasOwner()) {
      y += 18;
      ownerY = headerY + 18;
    }
    if (header.hasRepo()) {
      y += 18;
      repoY = header.hasOwner() ? headerY + 36 : headerY + 18;
    }
    return new HeaderY(headerY, ownerY, repoY, y);
  }

  private static Columns columns(StatisticsCardModel card) {
    int right = WIDTH - PAD;
    int sparkRight = right;
    int changeRight = card.showMiniCharts() ? right - SPARK_W - 10 : right;
    int totalRight = card.showChange() ? changeRight - CHANGE_COL : changeRight;
    return new Columns(sparkRight, changeRight, totalRight, PAD + 22);
  }
}
