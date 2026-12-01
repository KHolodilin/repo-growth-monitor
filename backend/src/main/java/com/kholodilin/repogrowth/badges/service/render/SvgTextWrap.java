package com.kholodilin.repogrowth.badges.service.render;

import java.util.ArrayList;
import java.util.List;

/** Approximate SVG text wrapping for sans-serif badges (no font metrics available server-side). */
final class SvgTextWrap {
  private SvgTextWrap() {}

  /**
   * Wraps {@code text} into at most {@code maxLines} lines that fit {@code maxCharsPerLine}. Prefers
   * breaks on spaces and hyphens; long tokens are hard-split. When content does not fit, the last
   * line ends with {@code ...}.
   */
  static List<String> wrap(String text, int maxCharsPerLine, int maxLines) {
    if (text == null || text.isBlank() || maxCharsPerLine < 1 || maxLines < 1) {
      return List.of();
    }
    String normalized = text.trim().replaceAll("\\s+", " ");
    List<String> tokens = tokenize(normalized, maxCharsPerLine);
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
      boolean glue = token.startsWith("-") || current.toString().endsWith("-");
      int extra = glue ? 0 : 1;
      if (current.length() + extra + token.length() <= maxCharsPerLine) {
        if (!glue) {
          current.append(' ');
        }
        current.append(token);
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
      String last = lines.getLast();
      int keep = Math.max(0, Math.min(last.length(), maxCharsPerLine - 3));
      lines.set(lines.size() - 1, last.substring(0, keep).stripTrailing() + "...");
    }
    return List.copyOf(lines);
  }

  private static List<String> tokenize(String text, int maxCharsPerLine) {
    List<String> tokens = new ArrayList<>();
    for (String raw : text.split(" ")) {
      int start = 0;
      for (int i = 0; i < raw.length(); i++) {
        if (raw.charAt(i) == '-' && i + 1 < raw.length()) {
          String part = raw.substring(start, i + 1);
          addParts(tokens, part, maxCharsPerLine);
          start = i + 1;
        }
      }
      if (start < raw.length()) {
        addParts(tokens, raw.substring(start), maxCharsPerLine);
      }
    }
    return tokens;
  }

  private static void addParts(List<String> tokens, String raw, int maxCharsPerLine) {
    if (raw.length() <= maxCharsPerLine) {
      tokens.add(raw);
      return;
    }
    int i = 0;
    while (i < raw.length()) {
      int end = Math.min(raw.length(), i + maxCharsPerLine);
      tokens.add(raw.substring(i, end));
      i = end;
    }
  }
}
