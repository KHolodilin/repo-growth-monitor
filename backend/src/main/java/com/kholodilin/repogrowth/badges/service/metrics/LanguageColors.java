package com.kholodilin.repogrowth.badges.service.metrics;

import java.util.Locale;
import java.util.Map;

/** Stable language color map for Top repositories badges (inline, no external assets). */
public final class LanguageColors {
  private static final Map<String, String> COLORS =
      Map.ofEntries(
          Map.entry("java", "#b07219"),
          Map.entry("javascript", "#f1e05a"),
          Map.entry("typescript", "#3178c6"),
          Map.entry("python", "#3572a5"),
          Map.entry("go", "#00add8"),
          Map.entry("rust", "#dea584"),
          Map.entry("kotlin", "#a97bff"),
          Map.entry("c", "#555555"),
          Map.entry("c++", "#f34b7d"),
          Map.entry("c#", "#178600"),
          Map.entry("ruby", "#701516"),
          Map.entry("php", "#4f5d95"),
          Map.entry("swift", "#f05138"),
          Map.entry("shell", "#89e051"),
          Map.entry("html", "#e34c26"),
          Map.entry("css", "#563d7c"),
          Map.entry("dockerfile", "#384d54"),
          Map.entry("scala", "#c22d40"));

  private LanguageColors() {}

  public static String color(String language) {
    if (language == null || language.isBlank()) {
      return "#8b949e";
    }
    return COLORS.getOrDefault(language.toLowerCase(Locale.ROOT), "#8b949e");
  }
}
