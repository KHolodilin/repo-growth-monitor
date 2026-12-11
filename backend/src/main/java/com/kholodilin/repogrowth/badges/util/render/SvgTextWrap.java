package com.kholodilin.repogrowth.badges.util.render;

import java.util.List;

/** Approximate SVG text wrapping for sans-serif badges (no font metrics available server-side). */
public final class SvgTextWrap {
  private SvgTextWrap() {}

  /**
   * Wraps {@code text} into at most {@code maxLines} lines that fit {@code maxCharsPerLine}.
   * Prefers breaks on spaces and hyphens; long tokens are hard-split. When content does not fit,
   * the last line ends with {@code ...}.
   */
  public static List<String> wrap(String text, int maxCharsPerLine, int maxLines) {
    if (text == null || text.isBlank() || maxCharsPerLine < 1 || maxLines < 1) {
      return List.of();
    }
    String normalized = text.trim().replaceAll("\\s+", " ");
    List<String> tokens = SvgTextTokenizer.tokenize(normalized, maxCharsPerLine);
    return SvgTextLinePacker.pack(tokens, maxCharsPerLine, maxLines);
  }
}
