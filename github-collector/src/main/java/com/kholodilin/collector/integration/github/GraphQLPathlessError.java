package com.kholodilin.collector.integration.github;

import tools.jackson.databind.JsonNode;

/** A GraphQL HTTP 200 error that names no alias. The batch must not fan out to REST. */
final class GraphQLPathlessError {
  private GraphQLPathlessError() {}

  static String message(JsonNode root) {
    if (root == null || !root.isObject() || hasPayload(root.get("data"))) {
      return null;
    }
    return first(root.get("errors"));
  }

  private static boolean hasPayload(JsonNode data) {
    return data != null && data.isObject() && !data.isEmpty();
  }

  private static String first(JsonNode errors) {
    if (errors == null || !errors.isArray()) {
      return null;
    }
    for (JsonNode error : errors) {
      String message = text(error);
      if (message != null) {
        return message;
      }
    }
    return null;
  }

  private static String text(JsonNode error) {
    if (error == null || !error.isObject() || !missingPath(error.get("path"))) {
      return null;
    }
    return error.hasNonNull("message") ? error.get("message").asText() : "graphql_error";
  }

  private static boolean missingPath(JsonNode path) {
    return path == null || path.isNull() || !path.isArray() || path.isEmpty();
  }
}
