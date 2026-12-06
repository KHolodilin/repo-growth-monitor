package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import java.util.EnumMap;
import java.util.Map;

/** Inline SVG path fragments for metric icons (16×16 viewBox). */
public final class MetricIconPaths {
  private static final Map<BadgeMetric, String> PATHS = new EnumMap<>(BadgeMetric.class);

  static {
    String stars = "M8 1.5l1.8 3.6 4 .6-2.9 2.8.7 4L8 10.8 4.4 12.9l.7-4L2.2 5.7l4-.6z";
    String forks =
        "M5 3a2 2 0 1 1-2 2v2a2 2 0 0 0 2 2h2v2a2 2 0 1 1-2 0V9H5a4 4 0 0 1-4-4V5a2 2 0 0 1 2-2zm6 0a2 2 0 0 1 2 2v.5a4 4 0 0 1-4 4H9v2a2 2 0 1 0 2 0v-1.5h.5A2 2 0 0 0 13.5 5V5a2 2 0 0 0-2-2z";
    String watchers =
        "M8 3C4.5 3 1.7 5.1 1 8c.7 2.9 3.5 5 7 5s6.3-2.1 7-5c-.7-2.9-3.5-5-7-5zm0 8a3 3 0 1 1 0-6 3 3 0 0 1 0 6z";
    String contributors = "M8 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6zm-5.5 6a5.5 5.5 0 0 1 11 0v1h-11v-1z";
    String views =
        "M1 8s3-5 7-5 7 5 7 5-3 5-7 5-7-5-7-5zm7 2.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z";
    String visitors = "M8 7a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM3 14a5 5 0 0 1 10 0v1H3v-1z";
    String clones = "M6 2h7v7H6V2zm-3 3h2v7h7v2H3V5z";
    String repositories = "M3 2h10v12H3V2zm2 2v2h6V4H5zm0 4v2h6V8H5z";
    PATHS.put(BadgeMetric.STARS, stars);
    PATHS.put(BadgeMetric.STARS_GAINED, stars);
    PATHS.put(BadgeMetric.FORKS, forks);
    PATHS.put(BadgeMetric.WATCHERS, watchers);
    PATHS.put(BadgeMetric.UNIQUE_CONTRIBUTORS, contributors);
    PATHS.put(BadgeMetric.VIEWS, views);
    PATHS.put(BadgeMetric.PROFILE_VIEWS, views);
    PATHS.put(BadgeMetric.VISITORS, visitors);
    PATHS.put(BadgeMetric.CLONES, clones);
    PATHS.put(BadgeMetric.UNIQUE_CLONERS, clones);
    PATHS.put(BadgeMetric.REPOSITORIES, repositories);
  }

  private MetricIconPaths() {}

  public static String path(BadgeMetric metric) {
    return PATHS.get(metric);
  }

  public static String icon(BadgeMetric metric, String color, double x, double y) {
    return icon(metric, color, x, y, 16);
  }

  public static String icon(BadgeMetric metric, String color, double x, double y, double size) {
    double scale = size / 16.0;
    return "<g transform=\"translate("
        + x
        + ","
        + y
        + ") scale("
        + scale
        + ")\"><path fill=\""
        + color
        + "\" d=\""
        + path(metric)
        + "\"/></g>";
  }
}
