package com.kholodilin.collector.util;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Classifies per-alias GraphQL errors inside a batch response (TZ §7.2 / IT30). Successful aliases
 * are applied once; terminal permission failures must not be retried; transient failures may be
 * retried in isolation.
 */
public final class GraphQLPartialAliasOutcomes {
  public enum Outcome {
    TERMINAL_ALIAS_FAILURE,
    RETRYABLE_ALIAS_FAILURE
  }

  private static final List<String> TERMINAL_MARKERS =
      List.of("forbidden", "resource not accessible", "could not resolve", "not found", "denied");

  private static final List<String> RETRYABLE_MARKERS =
      List.of("rate limit", "timeout", "internal error", "temporarily", "service unavailable");

  private GraphQLPartialAliasOutcomes() {}

  public static Outcome classifyAliasError(String message) {
    String m = message == null ? "" : message.toLowerCase(Locale.ROOT);
    if (containsAny(m, TERMINAL_MARKERS)) {
      return Outcome.TERMINAL_ALIAS_FAILURE;
    }
    if (containsAny(m, RETRYABLE_MARKERS)) {
      return Outcome.RETRYABLE_ALIAS_FAILURE;
    }
    return Outcome.TERMINAL_ALIAS_FAILURE;
  }

  public static Map<String, Outcome> outcomesByAlias(Map<String, String> errorsByAlias) {
    Objects.requireNonNull(errorsByAlias, "errorsByAlias");
    Map<String, Outcome> out = new LinkedHashMap<>();
    for (Map.Entry<String, String> e : errorsByAlias.entrySet()) {
      out.put(e.getKey(), classifyAliasError(e.getValue()));
    }
    return Map.copyOf(out);
  }

  public static List<String> aliasesToRetry(Map<String, String> errorsByAlias) {
    return outcomesByAlias(errorsByAlias).entrySet().stream()
        .filter(e -> e.getValue() == Outcome.RETRYABLE_ALIAS_FAILURE)
        .map(Map.Entry::getKey)
        .toList();
  }

  public static List<String> terminalAliases(Map<String, String> errorsByAlias) {
    return outcomesByAlias(errorsByAlias).entrySet().stream()
        .filter(e -> e.getValue() == Outcome.TERMINAL_ALIAS_FAILURE)
        .map(Map.Entry::getKey)
        .toList();
  }

  private static boolean containsAny(String haystack, List<String> markers) {
    for (String marker : markers) {
      if (haystack.contains(marker)) {
        return true;
      }
    }
    return false;
  }
}
