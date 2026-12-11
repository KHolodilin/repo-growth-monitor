package com.kholodilin.collector.model.github;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * GitHub {@code /languages} observation: language name → byte count. Empty map means a successful
 * empty repository, not a missing observation.
 */
public final class LanguageBreakdown {
  private final Map<String, Long> bytesByLanguage;

  public LanguageBreakdown(Map<String, Long> bytesByLanguage) {
    Objects.requireNonNull(bytesByLanguage, "bytesByLanguage");
    Map<String, Long> copy = new LinkedHashMap<>();
    for (Map.Entry<String, Long> entry : bytesByLanguage.entrySet()) {
      putValidated(copy, entry.getKey(), entry.getValue());
    }
    this.bytesByLanguage = Map.copyOf(copy);
  }

  private static void putValidated(Map<String, Long> copy, String language, Long bytes) {
    if (language == null || language.isBlank()) {
      throw new IllegalArgumentException("language must not be blank");
    }
    if (bytes == null || bytes < 0) {
      throw new IllegalArgumentException("bytes must be a non-negative integer");
    }
    if (copy.put(language, bytes) != null) {
      throw new IllegalArgumentException("duplicate language: " + language);
    }
  }

  public static LanguageBreakdown empty() {
    return new LanguageBreakdown(Map.of());
  }

  public Map<String, Long> bytesByLanguage() {
    return bytesByLanguage;
  }

  public boolean isEmpty() {
    return bytesByLanguage.isEmpty();
  }

  public List<Map.Entry<String, Long>> entries() {
    return new ArrayList<>(bytesByLanguage.entrySet());
  }
}
