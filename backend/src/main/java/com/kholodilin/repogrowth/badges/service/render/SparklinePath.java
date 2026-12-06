package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import java.util.List;
import java.util.Locale;

public final class SparklinePath {
  private SparklinePath() {}

  public static String path(List<ChartPoint> points, double width, double height) {
    return polyline(points, width, height, false);
  }

  /** Step chart: horizontal then vertical segments (Total over time). */
  public static String stepPath(List<ChartPoint> points, double width, double height) {
    return polyline(points, width, height, true);
  }

  private static String polyline(
      List<ChartPoint> points, double width, double height, boolean step) {
    if (points == null || points.isEmpty()) {
      return "";
    }
    if (points.size() == 1) {
      double y = height / 2.0;
      return String.format(Locale.US, "M0,%.2f L%.2f,%.2f", y, width, y);
    }
    long min = points.stream().mapToLong(ChartPoint::value).min().orElse(0L);
    long max = points.stream().mapToLong(ChartPoint::value).max().orElse(0L);
    if (min > 0) {
      min = 0;
    }
    double range = Math.max(1.0, (double) max - (double) min);
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < points.size(); i++) {
      double x = width * i / (points.size() - 1.0);
      double y = height - (points.get(i).value() - min) / range * height;
      y = Math.max(0.5, Math.min(height - 0.5, y));
      if (i == 0) {
        sb.append(String.format(Locale.US, "M%.2f,%.2f", x, y));
      } else if (step) {
        sb.append(String.format(Locale.US, " H%.2f V%.2f", x, y));
      } else {
        sb.append(String.format(Locale.US, " L%.2f,%.2f", x, y));
      }
    }
    return sb.toString();
  }
}
