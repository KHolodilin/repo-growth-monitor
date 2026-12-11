package com.kholodilin.collector.util;

import com.kholodilin.collector.model.IncompleteObservationException;
import tools.jackson.databind.JsonNode;

/** Shared structural JSON readers for GitHub observation mappers. */
public final class JsonObservationFields {
  private JsonObservationFields() {}

  public static void requirePositivePageSize(int requestedPageSize) {
    if (requestedPageSize <= 0) {
      throw new IncompleteObservationException();
    }
  }

  public static boolean isAbsentJson(JsonNode node) {
    return node == null || node.isNull() || node.isMissingNode();
  }

  public static boolean present(JsonNode node) {
    return node != null && !node.isNull() && !node.isMissingNode();
  }

  public static void requireObject(JsonNode node) {
    if (isAbsentJson(node) || !node.isObject()) {
      throw new IncompleteObservationException();
    }
  }

  public static JsonNode requireArrayNode(JsonNode node) {
    if (isAbsentJson(node) || !node.isArray()) {
      throw new IncompleteObservationException();
    }
    return node;
  }

  public static JsonNode requiredArray(JsonNode node, String field) {
    if (node == null || !node.has(field)) {
      throw new IncompleteObservationException();
    }
    JsonNode value = node.get(field);
    if (value == null || value.isNull() || !value.isArray()) {
      throw new IncompleteObservationException();
    }
    return value;
  }

  public static String requiredGithubId(JsonNode node, String field) {
    if (node == null || !node.hasNonNull(field)) {
      throw new IncompleteObservationException();
    }
    return githubIdValue(node.get(field));
  }

  private static String githubIdValue(JsonNode value) {
    if (value.isIntegralNumber()) {
      return integralGithubId(value);
    }
    if (value.isString()) {
      return textualGithubId(value);
    }
    throw new IncompleteObservationException();
  }

  private static String integralGithubId(JsonNode value) {
    if (!value.canConvertToLong()) {
      throw new IncompleteObservationException();
    }
    return Long.toString(value.asLong());
  }

  private static String textualGithubId(JsonNode value) {
    String text = value.asText().trim();
    if (text.isBlank()) {
      throw new IncompleteObservationException();
    }
    return text;
  }
}
