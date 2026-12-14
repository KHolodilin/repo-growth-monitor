package com.kholodilin.repogrowth.badges.util.render;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits badge text into wrap tokens, preserving hyphen soft-breaks and hard-splitting long runs.
 */
public final class SvgTextTokenizer {
  private SvgTextTokenizer() {}

  public static List<String> tokenize(String text, int maxCharsPerLine) {
    List<String> tokens = new ArrayList<>();
    for (String raw : text.split(" ")) {
      int start = 0;
      for (int i = 0; i < raw.length(); i++) {
        if (raw.charAt(i) == '-' && i + 1 < raw.length()) {
          addParts(tokens, raw.substring(start, i + 1), maxCharsPerLine);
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
