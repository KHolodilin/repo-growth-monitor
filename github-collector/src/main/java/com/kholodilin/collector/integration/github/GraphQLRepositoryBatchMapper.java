package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tools.jackson.databind.JsonNode;

/**
 * Maps a multi-alias GraphQL repository payload into per-target observations. Preserves successful
 * aliases when sibling aliases fail (TZ §7.2 / U22).
 */
public final class GraphQLRepositoryBatchMapper {
  private GraphQLRepositoryBatchMapper() {}

  public static Map<String, RepositoryObservation> map(JsonNode root, List<Target> targets) {
    Objects.requireNonNull(root, "root");
    Objects.requireNonNull(targets, "targets");
    JsonNode data = root.get("data");
    Map<String, RepositoryObservation> out = new LinkedHashMap<>();
    if (data == null || !data.isObject()) {
      return Map.copyOf(out);
    }
    for (Target target : targets) {
      JsonNode node = data.get(target.alias());
      if (node == null || node.isNull() || !node.isObject()) {
        continue;
      }
      out.put(target.alias(), toObservation(node));
    }
    return Map.copyOf(out);
  }

  /** Paths of GraphQL errors that name an alias (first path segment). */
  public static Map<String, String> errorsByAlias(JsonNode root) {
    Objects.requireNonNull(root, "root");
    Map<String, String> out = new LinkedHashMap<>();
    JsonNode errors = root.get("errors");
    if (errors == null || !errors.isArray()) {
      return Map.copyOf(out);
    }
    for (JsonNode error : errors) {
      putAliasError(out, error);
    }
    return Map.copyOf(out);
  }

  /**
   * HTTP 200 with an error and no path and no data is a shared failure. Dropping it would fan the
   * whole batch into single REST calls.
   */
  public static String sharedPathlessError(JsonNode root) {
    return GraphQLPathlessError.message(root);
  }

  private static void putAliasError(Map<String, String> out, JsonNode error) {
    if (error == null || !error.isObject()) {
      return;
    }
    String message = error.hasNonNull("message") ? error.get("message").asText() : "graphql_error";
    JsonNode path = error.get("path");
    if (path != null && path.isArray() && path.size() > 0 && path.get(0).isString()) {
      out.put(path.get(0).asText(), message);
    }
  }

  static RepositoryObservation toObservation(JsonNode node) {
    return new RepositoryObservation(
        text(node, "databaseId"),
        text(node, "name"),
        text(node, "nameWithOwner"),
        textOrNull(node, "description"),
        bool(node, "isPrivate"),
        textOrNull(node, "visibility"),
        nestedName(node, "defaultBranchRef"),
        nestedName(node, "primaryLanguage"),
        bool(node, "isFork"),
        bool(node, "isArchived"),
        Math.max(0L, number(node, "stargazerCount")),
        nestedTotalCount(node, "watchers"),
        Math.max(0L, number(node, "forkCount")),
        openIssuesLikeRest(node),
        textOrNull(node, "url"),
        instantOrNull(node, "createdAt"),
        instantOrNull(node, "updatedAt"),
        instantOrNull(node, "pushedAt"),
        owner(node.get("owner")),
        topics(node),
        textOrNull(node, "homepageUrl"),
        nestedKey(node, "licenseInfo"));
  }

  private static RepositoryObservation.OwnerObservation owner(JsonNode ownerNode) {
    if (ownerNode == null || !ownerNode.isObject()) {
      return null;
    }
    return new RepositoryObservation.OwnerObservation(
        textOrNull(ownerNode, "databaseId"),
        text(ownerNode, "login"),
        textOrNull(ownerNode, "__typename"),
        textOrNull(ownerNode, "avatarUrl"),
        textOrNull(ownerNode, "url"));
  }

  private static Long nestedTotalCount(JsonNode node, String field) {
    JsonNode nested = node.get(field);
    if (nested == null
        || !nested.isObject()
        || !nested.hasNonNull("totalCount")
        || !nested.get("totalCount").isNumber()) {
      return null;
    }
    long value = nested.get("totalCount").asLong();
    return value < 0 ? null : value;
  }

  private static long nestedTotalCountOrZero(JsonNode node, String field) {
    Long value = nestedTotalCount(node, field);
    return value == null ? 0L : value;
  }

  /** REST {@code open_issues_count} includes open pull requests. GraphQL issues do not. */
  private static long openIssuesLikeRest(JsonNode node) {
    return Math.max(
        0L, nestedTotalCountOrZero(node, "issues") + nestedTotalCountOrZero(node, "pullRequests"));
  }

  /** Absent topic field keeps stored topics. An explicit empty connection clears them. */
  private static List<String> topics(JsonNode node) {
    JsonNode topics = node.get("repositoryTopics");
    if (topics == null || topics.isNull()) {
      return null;
    }
    JsonNode nodes = topics.get("nodes");
    if (nodes == null || !nodes.isArray()) {
      return List.of();
    }
    java.util.ArrayList<String> names = new java.util.ArrayList<>();
    for (JsonNode entry : nodes) {
      String name = topicName(entry);
      if (name != null) {
        names.add(name);
      }
    }
    return List.copyOf(names);
  }

  private static String topicName(JsonNode entry) {
    if (entry == null || !entry.isObject() || !entry.hasNonNull("topic")) {
      return null;
    }
    JsonNode topic = entry.get("topic");
    if (!topic.hasNonNull("name") || topic.get("name").asText().isBlank()) {
      return null;
    }
    return topic.get("name").asText().trim();
  }

  private static String nestedName(JsonNode node, String field) {
    JsonNode nested = node.get(field);
    if (nested != null && nested.isObject() && nested.hasNonNull("name")) {
      return nested.get("name").asText();
    }
    return null;
  }

  private static String nestedKey(JsonNode node, String field) {
    JsonNode nested = node.get(field);
    if (nested != null && nested.isObject() && nested.hasNonNull("key")) {
      return nested.get("key").asText();
    }
    return null;
  }

  private static String text(JsonNode node, String field) {
    if (!node.hasNonNull(field)) {
      throw new IllegalArgumentException("Missing field " + field);
    }
    JsonNode value = node.get(field);
    return value.isNumber() ? Long.toString(value.asLong()) : value.asText();
  }

  private static String textOrNull(JsonNode node, String field) {
    if (!node.hasNonNull(field)) {
      return null;
    }
    JsonNode value = node.get(field);
    return value.isNumber() ? Long.toString(value.asLong()) : value.asText();
  }

  private static boolean bool(JsonNode node, String field) {
    return node.hasNonNull(field) && node.get(field).asBoolean();
  }

  private static long number(JsonNode node, String field) {
    return node.hasNonNull(field) && node.get(field).isNumber() ? node.get(field).asLong() : 0L;
  }

  private static Instant instantOrNull(JsonNode node, String field) {
    if (!node.hasNonNull(field)) {
      return null;
    }
    try {
      return Instant.parse(node.get(field).asText());
    } catch (RuntimeException ignored) {
      return null;
    }
  }
}
