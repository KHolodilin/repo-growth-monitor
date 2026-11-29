package com.kholodilin.repogrowth.badges.model;

/** Escapes text for safe inclusion in SVG markup. Deterministic and side-effect free. */
public final class SvgEscape {
  private SvgEscape() {}

  public static String text(String value) {
    if (value == null || value.isEmpty()) {
      return "";
    }
    StringBuilder out = new StringBuilder(value.length() + 16);
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      switch (c) {
        case '&' -> out.append("&amp;");
        case '<' -> out.append("&lt;");
        case '>' -> out.append("&gt;");
        case '"' -> out.append("&quot;");
        case '\'' -> out.append("&apos;");
        default -> {
          if (c == '\n' || c == '\r' || c == '\t') {
            out.append(' ');
          } else if (c >= 0x20) {
            out.append(c);
          }
        }
      }
    }
    return out.toString();
  }

  public static String attr(String value) {
    return text(value);
  }
}
