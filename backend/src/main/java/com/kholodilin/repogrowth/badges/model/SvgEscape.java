package com.kholodilin.repogrowth.badges.model;

/** Escapes text for safe inclusion in SVG markup. Deterministic and side-effect free. */
public final class SvgEscape {
  private static final String[] ASCII = new String[128];

  static {
    ASCII['&'] = "&amp;";
    ASCII['<'] = "&lt;";
    ASCII['>'] = "&gt;";
    ASCII['"'] = "&quot;";
    ASCII['\''] = "&apos;";
    ASCII['\n'] = " ";
    ASCII['\r'] = " ";
    ASCII['\t'] = " ";
  }

  private SvgEscape() {}

  public static String text(String value) {
    if (value == null || value.isEmpty()) {
      return "";
    }
    StringBuilder out = new StringBuilder(value.length() + 16);
    for (int i = 0; i < value.length(); i++) {
      appendEscaped(out, value.charAt(i));
    }
    return out.toString();
  }

  public static String attr(String value) {
    return text(value);
  }

  private static void appendEscaped(StringBuilder out, char c) {
    if (c < ASCII.length && ASCII[c] != null) {
      out.append(ASCII[c]);
      return;
    }
    if (c >= 0x20) {
      out.append(c);
    }
  }
}
