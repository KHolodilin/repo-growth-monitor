package com.kholodilin.collector.util;

import com.kholodilin.collector.model.IncompleteObservationException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/** Scalar/text/boolean/date readers for GitHub observation JSON. */
public final class JsonObservationScalars {
  private JsonObservationScalars() {}

  public static String requiredText(JsonNode node, String field) {
    if (node == null || !node.hasNonNull(field)) {
      throw new IncompleteObservationException();
    }
    JsonNode value = node.get(field);
    if (!value.isString()) {
      throw new IncompleteObservationException();
    }
    String text = value.asText().trim();
    if (text.isBlank()) {
      throw new IncompleteObservationException();
    }
    return text;
  }

  public static String optionalText(JsonNode node, String field) {
    if (node == null || !node.has(field) || node.get(field).isNull()) {
      return null;
    }
    JsonNode value = node.get(field);
    if (!value.isString()) {
      throw new IncompleteObservationException();
    }
    String text = value.asText();
    return text.isBlank() ? null : text;
  }

  public static boolean requiredBoolean(JsonNode node, String field) {
    if (node == null || !node.hasNonNull(field) || !node.get(field).isBoolean()) {
      throw new IncompleteObservationException();
    }
    return node.get(field).asBoolean();
  }

  public static boolean optionalBoolean(JsonNode node, String field, boolean fallback) {
    if (node == null || !node.has(field) || node.get(field).isNull()) {
      return fallback;
    }
    if (!node.get(field).isBoolean()) {
      throw new IncompleteObservationException();
    }
    return node.get(field).asBoolean();
  }

  public static Instant optionalInstant(JsonNode node, String field) {
    String text = optionalText(node, field);
    if (text == null) {
      return null;
    }
    try {
      return Instant.parse(text);
    } catch (DateTimeParseException error) {
      throw new IncompleteObservationException();
    }
  }

  public static long requiredNonNegativeLong(JsonNode node, String field) {
    if (node == null || !node.hasNonNull(field)) {
      throw new IncompleteObservationException();
    }
    JsonNode value = node.get(field);
    if (!value.isIntegralNumber() || !value.canConvertToLong()) {
      throw new IncompleteObservationException();
    }
    long number = value.asLong();
    if (number < 0) {
      throw new IncompleteObservationException();
    }
    return number;
  }

  public static LocalDate requiredUtcDate(JsonNode node, String field) {
    String timestamp = requiredText(node, field);
    try {
      return Instant.parse(timestamp).atZone(ZoneOffset.UTC).toLocalDate();
    } catch (DateTimeParseException error) {
      throw new IncompleteObservationException();
    }
  }

  public static boolean optionalIncompleteResults(JsonNode data) {
    if (!data.has("incomplete_results")) {
      return false;
    }
    JsonNode value = data.get("incomplete_results");
    if (value == null || value.isNull() || !value.isBoolean()) {
      throw new IncompleteObservationException();
    }
    return value.asBoolean();
  }
}
