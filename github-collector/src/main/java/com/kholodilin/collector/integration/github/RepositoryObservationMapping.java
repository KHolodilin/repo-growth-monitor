package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.util.JsonObservationFields.*;
import static com.kholodilin.collector.util.JsonObservationScalars.*;

import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryPage;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Maps repository list/detail JSON into typed observations. */
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class RepositoryObservationMapping {
  RepositoryObservation repository(JsonNode remote) {
    requireObject(remote);
    Long watchers =
        remote.hasNonNull("subscribers_count")
            ? requiredNonNegativeLong(remote, "subscribers_count")
            : null;
    return new RepositoryObservation(
        requiredGithubId(remote, "id"),
        requiredText(remote, "name"),
        requiredText(remote, "full_name"),
        optionalText(remote, "description"),
        requiredBoolean(remote, "private"),
        optionalText(remote, "visibility"),
        optionalText(remote, "default_branch"),
        optionalText(remote, "language"),
        requiredBoolean(remote, "fork"),
        requiredBoolean(remote, "archived"),
        requiredNonNegativeLong(remote, "stargazers_count"),
        watchers,
        requiredNonNegativeLong(remote, "forks_count"),
        requiredNonNegativeLong(remote, "open_issues_count"),
        optionalText(remote, "html_url"),
        optionalInstant(remote, "created_at"),
        optionalInstant(remote, "updated_at"),
        optionalInstant(remote, "pushed_at"),
        owner(remote.get("owner")),
        topics(remote),
        optionalText(remote, "homepage"),
        licenseKey(remote));
  }

  RepositoryPage repositoriesPage(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<RepositoryObservation> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(repository(row));
    }
    return new RepositoryPage(items, array.size() == requestedPageSize);
  }

  List<RepositoryObservation> ownedRepositories(RepositoryPage page, String ownerLogin) {
    List<RepositoryObservation> owned = new ArrayList<>();
    for (RepositoryObservation item : page.items()) {
      if (item.owner() != null && item.owner().login().equalsIgnoreCase(ownerLogin)) {
        owned.add(item);
      }
    }
    return List.copyOf(owned);
  }

  private static RepositoryObservation.OwnerObservation owner(JsonNode ownerNode) {
    if (ownerNode == null || ownerNode.isNull()) {
      return null;
    }
    requireObject(ownerNode);
    return new RepositoryObservation.OwnerObservation(
        requiredGithubId(ownerNode, "id"),
        requiredText(ownerNode, "login"),
        optionalText(ownerNode, "type"),
        optionalText(ownerNode, "avatar_url"),
        optionalText(ownerNode, "html_url"));
  }

  private static List<String> topics(JsonNode remote) {
    if (!remote.has("topics") || remote.get("topics").isNull()) {
      return null;
    }
    JsonNode values = remote.get("topics");
    if (!values.isArray()) {
      return null;
    }
    List<String> topics = new ArrayList<>();
    for (JsonNode topic : values) {
      if (topic != null && topic.isString() && !topic.asText().isBlank()) {
        topics.add(topic.asText().trim());
      }
    }
    return topics;
  }

  private static String licenseKey(JsonNode remote) {
    if (remote.hasNonNull("license") && remote.get("license").isObject()) {
      return optionalText(remote.get("license"), "key");
    }
    return null;
  }
}
