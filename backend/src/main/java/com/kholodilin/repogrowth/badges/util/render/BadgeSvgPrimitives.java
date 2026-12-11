package com.kholodilin.repogrowth.badges.util.render;

import com.kholodilin.repogrowth.badges.model.SvgEscape;

/** Shared SVG card chrome and text primitives for badge renderers. */
public final class BadgeSvgPrimitives {
  public static final String FONT = "Segoe UI,Helvetica,Arial,sans-serif";

  private BadgeSvgPrimitives() {}

  /** Opening {@code <svg>} root plus rounded card background/border rect. */
  public static String openCard(int width, int height, int rx, String background, String border) {
    return openCard(width, height, rx, background, border, null, null);
  }

  /**
   * Same as {@link #openCard(int, int, int, String, String)} with accessible {@code <title>} and
   * {@code <desc>} as the first children of the root.
   */
  public static String openCard(
      int width, int height, int rx, String background, String border, String title, String desc) {
    StringBuilder svg = new StringBuilder();
    svg.append(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"")
        .append(width)
        .append("\" height=\"")
        .append(height)
        .append("\" viewBox=\"0 0 ")
        .append(width)
        .append(' ')
        .append(height)
        .append("\">");
    if (title != null && !title.isBlank()) {
      svg.append("<title>").append(SvgEscape.text(title)).append("</title>");
    }
    if (desc != null && !desc.isBlank()) {
      svg.append("<desc>").append(SvgEscape.text(desc)).append("</desc>");
    }
    svg.append("<rect x=\"0.5\" y=\"0.5\" width=\"")
        .append(width - 1)
        .append("\" height=\"")
        .append(height - 1)
        .append("\" rx=\"")
        .append(rx)
        .append("\" fill=\"")
        .append(background)
        .append("\" stroke=\"")
        .append(border)
        .append("\"/>");
    return svg.toString();
  }

  /** Left-anchored SVG text node. */
  public static String text(int x, int y, int size, String weight, String fill, String content) {
    StringBuilder sb = new StringBuilder();
    sb.append("<text x=\"")
        .append(x)
        .append("\" y=\"")
        .append(y)
        .append("\" font-family=\"")
        .append(FONT)
        .append("\" font-size=\"")
        .append(size)
        .append('"');
    if (weight != null) {
      sb.append(" font-weight=\"").append(weight).append('"');
    }
    sb.append(" fill=\"")
        .append(fill)
        .append("\">")
        .append(SvgEscape.text(content == null ? "" : content))
        .append("</text>");
    return sb.toString();
  }

  /** Right-anchored SVG text node. */
  public static String endText(int x, int y, int size, String weight, String fill, String content) {
    StringBuilder sb = new StringBuilder();
    sb.append("<text x=\"")
        .append(x)
        .append("\" y=\"")
        .append(y)
        .append("\" text-anchor=\"end\" font-family=\"")
        .append(FONT)
        .append("\" font-size=\"")
        .append(size)
        .append('"');
    if (weight != null) {
      sb.append(" font-weight=\"").append(weight).append('"');
    }
    sb.append(" fill=\"")
        .append(fill)
        .append("\">")
        .append(SvgEscape.text(content == null ? "" : content))
        .append("</text>");
    return sb.toString();
  }
}
