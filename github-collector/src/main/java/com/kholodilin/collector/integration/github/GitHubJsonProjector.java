package com.kholodilin.collector.integration.github;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Projects GitHub list payloads onto the fields assigned collection needs. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubJsonProjector {
  private final JsonMapper json;

  public JsonNode project(String key, JsonNode raw) {
    if (raw.isNull()) {
      return raw;
    }
    if (key.equals("social-preview") && raw.hasNonNull("errors")) {
      return json.readTree("null");
    }
    if (key.startsWith("security:") || key.startsWith("issue-template:")) {
      return json.createObjectNode().put("exists", true);
    }
    List<String> fields = fieldsFor(key);
    if (fields == null) {
      return raw;
    }
    if (raw.isArray()) {
      var array = json.createArrayNode();
      for (var row : raw) {
        array.add(fields(row, fields));
      }
      return array;
    }
    return fields(raw, fields);
  }

  private static List<String> fieldsFor(String key) {
    if (key.startsWith("issues:")) {
      return List.of(
          "id",
          "number",
          "title",
          "state",
          "html_url",
          "created_at",
          "user",
          "labels",
          "pull_request");
    }
    if (key.startsWith("pulls:")) {
      return List.of(
          "id",
          "number",
          "title",
          "state",
          "merged",
          "html_url",
          "created_at",
          "merged_at",
          "user");
    }
    if (key.startsWith("releases:") || key.equals("latest-release")) {
      return List.of("id", "draft", "tag_name", "name", "html_url", "published_at", "created_at");
    }
    if (key.startsWith("contributors:")) {
      return List.of("id", "login", "type", "contributions");
    }
    return null;
  }

  private JsonNode fields(JsonNode raw, List<String> fields) {
    var projected = json.createObjectNode();
    for (String field : fields) {
      if (raw.has(field)) {
        projected.set(field, raw.get(field));
      }
    }
    return projected;
  }
}
