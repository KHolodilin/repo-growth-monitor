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
      if (error == null || !error.isObject()) {
        continue;
      }
      String message =
          error.hasNonNull("message") ? error.get("message").asText() : "graphql_error";
      JsonNode path = error.get("path");
      if (path != null && path.isArray() && path.size() > 0 && path.get(0).isString()) {
        out.put(path.get(0).asText(), message);
      }
    }
    return Map.copyOf(out);
  }

  static RepositoryObservation toObservation(JsonNode node) {
    Long watchers = null;
    JsonNode watchersNode = node.get("watchers");
    if (watchersNode != null
        && watchersNode.isObject()
        && watchersNode.hasNonNull("totalCount")
        && watchersNode.get("totalCount").isNumber()) {
      watchers = watchersNode.get("totalCount").asLong();
      if (watchers < 0) {
        watchers = null;
      }
    }
    JsonNode ownerNode = node.get("owner");
    RepositoryObservation.OwnerObservation owner = null;
    if (ownerNode != null && ownerNode.isObject()) {
      owner =
          new RepositoryObservation.OwnerObservation(
              textOrNull(ownerNode, "databaseId"),
              text(ownerNode, "login"),
              textOrNull(ownerNode, "__typename"),
              textOrNull(ownerNode, "avatarUrl"),
              textOrNull(ownerNode, "url"));
    }
    String defaultBranch = null;
    JsonNode branch = node.get("defaultBranchRef");
    if (branch != null && branch.isObject() && branch.hasNonNull("name")) {
      defaultBranch = branch.get("name").asText();
    }
    String language = null;
    JsonNode lang = node.get("primaryLanguage");
    if (lang != null && lang.isObject() && lang.hasNonNull("name")) {
      language = lang.get("name").asText();
    }
    String license = null;
    JsonNode licenseNode = node.get("licenseInfo");
    if (licenseNode != null && licenseNode.isObject() && licenseNode.hasNonNull("key")) {
      license = licenseNode.get("key").asText();
    }
    long openIssues = 0L;
    JsonNode issues = node.get("issues");
    if (issues != null && issues.isObject() && issues.hasNonNull("totalCount")) {
      openIssues = Math.max(0L, issues.get("totalCount").asLong());
    }
    return new RepositoryObservation(
        text(node, "databaseId"),
        text(node, "name"),
        text(node, "nameWithOwner"),
        textOrNull(node, "description"),
        bool(node, "isPrivate"),
        textOrNull(node, "visibility"),
        defaultBranch,
        language,
        bool(node, "isFork"),
        bool(node, "isArchived"),
        Math.max(0L, number(node, "stargazerCount")),
        watchers,
        Math.max(0L, number(node, "forkCount")),
        openIssues,
        textOrNull(node, "url"),
        instantOrNull(node, "createdAt"),
        instantOrNull(node, "updatedAt"),
        instantOrNull(node, "pushedAt"),
        owner,
        List.of(),
        textOrNull(node, "homepageUrl"),
        license);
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
