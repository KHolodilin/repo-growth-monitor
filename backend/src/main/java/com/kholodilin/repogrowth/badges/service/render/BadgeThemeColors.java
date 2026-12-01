package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;

public record BadgeThemeColors(
    String background, String border, String title, String muted, String value, String accent) {

  public static final String BAR_GREEN = "#3fb950";

  public static BadgeThemeColors of(BadgeTheme theme) {
    BadgeTheme concrete = theme == null ? BadgeTheme.LIGHT : theme.renderTheme();
    if (concrete == BadgeTheme.DARK) {
      return new BadgeThemeColors("#0d1117", "#30363d", "#e6edf3", "#8b949e", "#f0f6fc", "#58a6ff");
    }
    return new BadgeThemeColors("#ffffff", "#d0d7de", "#1f2328", "#656d76", "#1f2328", "#0969da");
  }

  public String barGreen() {
    return BAR_GREEN;
  }

  /** Positive delta text (Light {@code #1a7f37}, Dark {@code #3fb950}). */
  public String changePositive() {
    return isDark() ? "#3fb950" : "#1a7f37";
  }

  /** Negative delta text (Light {@code #cf222e}, Dark {@code #f85149}). */
  public String changeNegative() {
    return isDark() ? "#f85149" : "#cf222e";
  }

  public boolean isDark() {
    return background().equalsIgnoreCase("#0d1117");
  }

  /** GitHub mark fill on badge cards (white on dark canvas). */
  public String githubMark() {
    return isDark() ? "#ffffff" : "#24292f";
  }
}
