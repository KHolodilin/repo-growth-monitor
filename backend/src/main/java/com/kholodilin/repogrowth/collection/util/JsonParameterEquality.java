package com.kholodilin.repogrowth.collection.util;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Compares collection-request parameter JSON so Postgres {@code jsonb} text and Jackson text that
 * differ only by spacing or key order still count as the same work.
 */
public final class JsonParameterEquality {
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private JsonParameterEquality() {}

  public static boolean same(String stored, String next) {
    if (stored == null || stored.equals(next)) {
      return true;
    }
    if (next == null) {
      return false;
    }
    try {
      JsonNode left = JSON.readTree(stored);
      JsonNode right = JSON.readTree(next);
      return left.equals(right);
    } catch (JacksonException ex) {
      return false;
    }
  }
}
