package com.kholodilin.repogrowth.badges.service.render;

/** Shared footer copy for badge cards (period moved out of the header). */
public final class BadgeFooterTexts {
  private BadgeFooterTexts() {}

  /**
   * Left-side footer text: period label and/or data date, joined with a middle dot when both are
   * present.
   */
  public static String left(String periodLabel, String dataDate) {
    String period = periodLabel == null ? "" : periodLabel.trim();
    String date = dataDate == null ? "" : dataDate.trim();
    if (!period.isEmpty() && !date.isEmpty()) {
      return period + " · " + date;
    }
    if (!period.isEmpty()) {
      return period;
    }
    return date;
  }
}
