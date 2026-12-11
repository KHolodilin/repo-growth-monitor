package com.kholodilin.repogrowth.badges.util.render;

import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Axis label helpers for portfolio and compact badge charts. */
public final class PortfolioChartLabels {
  private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
  private static final DateTimeFormatter MONTH =
      DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

  private PortfolioChartLabels() {}

  public static List<String> yLabels(List<ChartPoint> points, boolean gains) {
    if (points == null || points.isEmpty()) {
      return List.of();
    }
    long min = points.stream().mapToLong(ChartPoint::value).min().orElse(0L);
    long max = points.stream().mapToLong(ChartPoint::value).max().orElse(0L);
    min = adjustMin(min, gains);
    max = adjustMax(max, gains);
    if (min == max) {
      return List.of(formatAxis(min), formatAxis(max == 0 ? 1 : max));
    }
    long mid = min + (max - min) / 2;
    return List.of(formatAxis(min), formatAxis(mid), formatAxis(max));
  }

  private static long adjustMin(long min, boolean gains) {
    if (!gains && min > 0) {
      return 0;
    }
    if (gains && min > 0) {
      return 0;
    }
    return min;
  }

  private static long adjustMax(long max, boolean gains) {
    if (gains && max < 0) {
      return 0;
    }
    return max;
  }

  private static String formatAxis(long value) {
    long abs = Math.abs(value);
    if (abs >= 1000) {
      double k = value / 1000.0;
      if (Math.abs(k - Math.rint(k)) < 0.05) {
        return String.format(Locale.US, "%.0fk", k);
      }
      return String.format(Locale.US, "%.1fk", k);
    }
    return Long.toString(value);
  }

  public static List<String> portfolioXLabels(
      Period period, PortfolioGrowthGrouping grouping, List<ChartPoint> points) {
    if (points == null || points.isEmpty()) {
      return List.of();
    }
    DateTimeFormatter formatter = portfolioFormatter(period, grouping);
    int targetLabels = portfolioTargetLabels(period);
    return spacedLabels(points, formatter, targetLabels);
  }

  private static DateTimeFormatter portfolioFormatter(
      Period period, PortfolioGrowthGrouping grouping) {
    DateTimeFormatter dayFmt = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);
    DateTimeFormatter monthYearFmt = DateTimeFormatter.ofPattern("MMM ''yy", Locale.ENGLISH);
    return switch (grouping) {
      case DAILY -> period == Period.D7 || period == Period.D30 ? dayFmt : monthYearFmt;
      case WEEKLY, MONTHLY -> monthYearFmt;
    };
  }

  private static int portfolioTargetLabels(Period period) {
    return switch (period) {
      case D7, D30 -> 3;
      case D90 -> 4;
      case Y1 -> 5;
      case ALL -> 4;
      default -> 4;
    };
  }

  private static List<String> spacedLabels(
      List<ChartPoint> points, DateTimeFormatter formatter, int targetLabels) {
    int n = points.size();
    List<String> labels = new ArrayList<>(n);
    for (int i = 0; i < n; i++) {
      labels.add("");
    }
    labels.set(0, points.getFirst().date().format(formatter));
    if (n == 1) {
      return labels;
    }
    labels.set(n - 1, points.getLast().date().format(formatter));
    fillInnerLabels(points, labels, formatter, targetLabels);
    return labels;
  }

  private static void fillInnerLabels(
      List<ChartPoint> points, List<String> labels, DateTimeFormatter formatter, int targetLabels) {
    int n = points.size();
    int inner = Math.max(0, targetLabels - 2);
    if (inner <= 0 || n <= 2) {
      return;
    }
    for (int k = 1; k <= inner; k++) {
      int idx = Math.round(k * (n - 1) / (float) (inner + 1));
      if (idx <= 0 || idx >= n - 1) {
        continue;
      }
      String candidate = points.get(idx).date().format(formatter);
      if (!candidate.equals(labels.get(0)) && !candidate.equals(labels.get(n - 1))) {
        labels.set(idx, candidate);
      }
    }
  }

  public static List<String> xLabels(Period period, List<ChartPoint> points) {
    if (points == null || points.isEmpty()) {
      return List.of();
    }
    int step = xLabelStep(period, points.size());
    DateTimeFormatter formatter = period == Period.ALL ? MONTH : DAY;
    List<String> labels = new ArrayList<>();
    for (int i = 0; i < points.size(); i++) {
      if (i == 0 || i == points.size() - 1 || i % step == 0) {
        labels.add(points.get(i).date().format(formatter));
      } else {
        labels.add("");
      }
    }
    return labels;
  }

  private static int xLabelStep(Period period, int size) {
    return switch (period) {
      case D7 -> 1;
      case D30 -> Math.max(1, size / 5);
      case D90 -> Math.max(1, size / 4);
      case ALL -> Math.max(1, size / 6);
      default -> Math.max(1, size / 5);
    };
  }
}
