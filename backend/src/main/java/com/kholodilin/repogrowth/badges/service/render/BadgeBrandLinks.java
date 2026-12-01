package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.SvgEscape;

/** Shared product URLs for badge SVG chrome (matches frontend {@code PROJECT_GITHUB}). */
public final class BadgeBrandLinks {
  public static final String PROJECT_GITHUB = "https://github.com/KHolodilin/repo-growth-monitor";
  public static final String FOOTER_LABEL = "Repo Growth Monitor ↗";

  private BadgeBrandLinks() {}

  /** Footer brand text wrapped in a working product link (href + xlink:href). */
  public static String footerLink(int x, int y, String fill, String fontFamily) {
    String href = SvgEscape.attr(PROJECT_GITHUB);
    return "<a href=\""
        + href
        + "\" xlink:href=\""
        + href
        + "\" target=\"_blank\" rel=\"noopener noreferrer\">"
        + "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" text-anchor=\"end\" font-family=\""
        + fontFamily
        + "\" font-size=\"11\" fill=\""
        + fill
        + "\">"
        + SvgEscape.text(FOOTER_LABEL)
        + "</text></a>";
  }
}
