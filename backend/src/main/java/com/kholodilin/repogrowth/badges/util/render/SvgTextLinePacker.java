package com.kholodilin.repogrowth.badges.util.render;

import java.util.ArrayList;
import java.util.List;

/** Packs wrap tokens into a fixed number of SVG text lines, ellipsizing overflow. */
public final class SvgTextLinePacker {
  private SvgTextLinePacker() {}

  public static List<String> pack(List<String> tokens, int maxCharsPerLine, int maxLines) {
    List<String> lines = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    int tokenIndex = 0;
    while (tokenIndex < tokens.size()) {
      String token = tokens.get(tokenIndex);
      if (current.isEmpty()) {
        current.append(token);
        tokenIndex++;
        continue;
      }
      if (fits(current, token, maxCharsPerLine)) {
        appendToken(current, token);
        tokenIndex++;
        continue;
      }
      lines.add(current.toString());
      current.setLength(0);
      if (lines.size() == maxLines) {
        break;
      }
    }
    boolean remaining = tokenIndex < tokens.size() || !current.isEmpty();
    if (lines.size() < maxLines && !current.isEmpty()) {
      lines.add(current.toString());
      remaining = tokenIndex < tokens.size();
    }
    if (remaining && !lines.isEmpty()) {
      ellipsizeLast(lines, maxCharsPerLine);
    }
    return List.copyOf(lines);
  }

  private static boolean fits(StringBuilder current, String token, int maxCharsPerLine) {
    boolean glue = token.startsWith("-") || current.toString().endsWith("-");
    int extra = glue ? 0 : 1;
    return current.length() + extra + token.length() <= maxCharsPerLine;
  }

  private static void appendToken(StringBuilder current, String token) {
    boolean glue = token.startsWith("-") || current.toString().endsWith("-");
    if (!glue) {
      current.append(' ');
    }
    current.append(token);
  }

  private static void ellipsizeLast(List<String> lines, int maxCharsPerLine) {
    String last = lines.getLast();
    int keep = Math.max(0, Math.min(last.length(), maxCharsPerLine - 3));
    lines.set(lines.size() - 1, last.substring(0, keep).stripTrailing() + "...");
  }
}
