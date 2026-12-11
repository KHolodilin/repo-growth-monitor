package com.kholodilin.repogrowth.badges.model.render;

/**
 * One language (or the aggregated Other tail) in a Most used languages card.
 *
 * @param share exact fraction of the known bytes, used for the composite bar
 * @param hundredths displayed share in hundredths of a percent (10000 = 100%)
 */
public record LanguageShareItem(
    String name, String color, long bytes, double share, int hundredths) {
  public LanguageShareItem {
    name = name == null ? "" : name;
    color = color == null ? "" : color;
  }
}
