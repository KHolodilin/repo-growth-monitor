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

  /** GitHub mark fill on badge cards (white on dark canvas). */
  public String githubMark() {
    BadgeTheme concrete =
        background().equalsIgnoreCase("#0d1117") ? BadgeTheme.DARK : BadgeTheme.LIGHT;
    return concrete == BadgeTheme.DARK ? "#ffffff" : "#24292f";
  }
}
