package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.util.JsonObservationFields.*;
import static com.kholodilin.collector.util.JsonObservationScalars.*;

import com.kholodilin.collector.model.github.IssuePullActor;
import com.kholodilin.collector.model.github.IssueObservation;
import com.kholodilin.collector.model.github.IssuePage;
import com.kholodilin.collector.model.github.PullObservation;
import com.kholodilin.collector.model.github.PullPage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Maps issue and pull-request page JSON into typed observations. */
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class IssuePullObservationMapping {
  IssuePage issuesPage(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<IssueObservation> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(issue(row));
    }
    return new IssuePage(items, array.size() == requestedPageSize);
  }

  PullPage pullsPage(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<PullObservation> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(pull(row));
    }
    return new PullPage(items, array.size() == requestedPageSize);
  }

  IssueObservation issue(JsonNode row) {
    IssuePullActor actor = actor(row);
    return new IssueObservation(
        Long.parseLong(requiredGithubId(row, "id")),
        optionalText(row, "title") == null ? "" : optionalText(row, "title"),
        optionalText(row, "state"),
        optionalText(row, "html_url"),
        optionalInstant(row, "created_at"),
        actor.login(),
        actor.type(),
        row.has("pull_request") && !row.get("pull_request").isNull(),
        goodFirstIssue(row));
  }

  PullObservation pull(JsonNode row) {
    IssuePullActor actor = actor(row);
    Instant mergedAt = optionalInstant(row, "merged_at");
    boolean merged = optionalBoolean(row, "merged", false) || mergedAt != null;
    return new PullObservation(
        Long.parseLong(requiredGithubId(row, "id")),
        optionalText(row, "title") == null ? "" : optionalText(row, "title"),
        optionalText(row, "html_url"),
        optionalInstant(row, "created_at"),
        mergedAt,
        actor.login(),
        actor.type(),
        merged);
  }

  private static IssuePullActor actor(JsonNode row) {
    if (row.hasNonNull("user") && row.get("user").isObject()) {
      return new IssuePullActor(
          optionalText(row.get("user"), "login"), optionalText(row.get("user"), "type"));
    }
    return new IssuePullActor(null, null);
  }

  private static boolean goodFirstIssue(JsonNode row) {
    if (!row.has("labels") || !row.get("labels").isArray()) {
      return false;
    }
    for (JsonNode label : row.get("labels")) {
      if (label != null
          && label.isObject()
          && label.hasNonNull("name")
          && label.get("name").isString()
          && "good first issue".equalsIgnoreCase(label.get("name").asText().trim())) {
        return true;
      }
    }
    return false;
  }
}
