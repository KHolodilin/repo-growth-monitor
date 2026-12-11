package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.util.JsonObservationFields.*;
import static com.kholodilin.collector.util.JsonObservationScalars.*;

import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.PopularSources;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.model.github.TrafficPrivateVisibility;
import com.kholodilin.collector.model.github.TrafficSeries;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Maps traffic, popular-sources, and search JSON into typed observations. */
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class TrafficSearchObservationMapping {
  TrafficSeries views(JsonNode root) {
    return trafficSeries(root, "views");
  }

  TrafficSeries clones(JsonNode root) {
    return trafficSeries(root, "clones");
  }

  PopularSources referrers(JsonNode data) {
    return popular(data, "referrer");
  }

  PopularSources popularPaths(JsonNode data) {
    return popular(data, "path");
  }

  SearchObservation search(JsonNode data, String trackedGithubId) {
    requireObject(data);
    long total = requiredNonNegativeLong(data, "total_count");
    boolean incomplete = optionalIncompleteResults(data);
    JsonNode itemsNode = requiredArray(data, "items");
    List<SearchObservation.Hit> items = new ArrayList<>();
    boolean allPublic = true;
    Integer position = null;
    int rank = 1;
    for (JsonNode row : itemsNode) {
      requireObject(row);
      String id = requiredGithubId(row, "id");
      if (id.equals(trackedGithubId)) {
        position = rank;
      }
      TrafficPrivateVisibility visibility = privateVisibility(row);
      boolean knownPublic = visibility == TrafficPrivateVisibility.PUBLIC;
      if (!knownPublic) {
        allPublic = false;
      }
      items.add(hit(row, id, knownPublic));
      rank++;
    }
    return new SearchObservation(total, incomplete, items, position, allPublic);
  }

  private static SearchObservation.Hit hit(JsonNode row, String id, boolean knownPublic) {
    String ownerLogin = "";
    if (row.hasNonNull("owner") && row.get("owner").isObject()) {
      String login = optionalText(row.get("owner"), "login");
      ownerLogin = login == null ? "" : login;
    }
    return new SearchObservation.Hit(
        id,
        requiredText(row, "full_name"),
        ownerLogin,
        requiredNonNegativeLong(row, "stargazers_count"),
        requiredNonNegativeLong(row, "forks_count"),
        optionalText(row, "language"),
        optionalText(row, "description"),
        optionalText(row, "html_url"),
        optionalInstant(row, "created_at"),
        optionalInstant(row, "updated_at"),
        optionalInstant(row, "pushed_at"),
        knownPublic);
  }

  private static TrafficSeries trafficSeries(JsonNode root, String arrayField) {
    requireObject(root);
    JsonNode series = requiredArray(root, arrayField);
    List<TrafficSeries.Bucket> buckets = new ArrayList<>();
    for (JsonNode row : series) {
      requireObject(row);
      LocalDate date = requiredUtcDate(row, "timestamp");
      buckets.add(
          new TrafficSeries.Bucket(
              date,
              requiredNonNegativeLong(row, "count"),
              requiredNonNegativeLong(row, "uniques")));
    }
    return new TrafficSeries(buckets);
  }

  private static PopularSources popular(JsonNode data, String keyField) {
    JsonNode array = requireArrayNode(data);
    List<PopularSources.Entry> entries = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      String title =
          row.hasNonNull("title") && row.get("title").isString() ? row.get("title").asText() : null;
      if (row.has("title") && !row.get("title").isNull() && !row.get("title").isString()) {
        throw new IncompleteObservationException();
      }
      entries.add(
          new PopularSources.Entry(
              requiredText(row, keyField),
              title,
              requiredNonNegativeLong(row, "count"),
              requiredNonNegativeLong(row, "uniques")));
    }
    return new PopularSources(entries);
  }

  private static TrafficPrivateVisibility privateVisibility(JsonNode row) {
    if (!row.has("private") || row.get("private").isNull()) {
      return TrafficPrivateVisibility.UNKNOWN;
    }
    JsonNode value = row.get("private");
    if (!value.isBoolean()) {
      return TrafficPrivateVisibility.UNKNOWN;
    }
    return value.asBoolean() ? TrafficPrivateVisibility.PRIVATE : TrafficPrivateVisibility.PUBLIC;
  }
}
