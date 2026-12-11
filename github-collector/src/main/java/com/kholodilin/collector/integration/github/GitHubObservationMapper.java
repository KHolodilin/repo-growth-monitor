package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.CommunityFilesObservation;
import com.kholodilin.collector.model.github.ContributorPage;
import com.kholodilin.collector.model.github.ContributorTotal;
import com.kholodilin.collector.model.github.IssuePage;
import com.kholodilin.collector.model.github.LanguageBreakdown;
import com.kholodilin.collector.model.github.PopularSources;
import com.kholodilin.collector.model.github.PullPage;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.ReleasePage;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryPage;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.model.github.SocialPreview;
import com.kholodilin.collector.model.github.TrafficSeries;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Converts GitHub {@link JsonNode} responses into typed observation models. No HTTP, queue,
 * checkpoint, service or repository access. Does not expose GitHub wire JSON to Snapshot.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubObservationMapper {
  private final RepositoryObservationMapping repositories;
  private final IssuePullObservationMapping issues;
  private final ContentObservationMapping content;
  private final TrafficSearchObservationMapping trafficSearch;

  public RepositoryObservation repository(JsonNode remote) {
    return repositories.repository(remote);
  }

  public ContributorPage contributors(JsonNode data, int requestedPageSize) {
    return content.contributors(data, requestedPageSize);
  }

  public ContributorTotal contributorTotal(JsonNode count) {
    return content.contributorTotal(count);
  }

  public ReadmeObservation readme(JsonNode node) {
    return content.readme(node);
  }

  public CommunityFilesObservation community(JsonNode node) {
    return content.community(node);
  }

  public CommitObservation commits(JsonNode node) {
    return content.commits(node);
  }

  public ReleaseObservation release(JsonNode node) {
    return content.release(node);
  }

  public SocialPreview socialPreview(JsonNode preview) {
    return content.socialPreview(preview);
  }

  /**
   * Presence probe for content checks. Expected inputs from {@link GitHubSourceReader}:
   *
   * <ul>
   *   <li>absent resource — {@code null} / JSON null (optional 404/403);
   *   <li>present resource — source marker {@code {"exists":true}} for {@code security:} / {@code
   *       issue-template:} keys.
   * </ul>
   */
  public boolean contentPresent(JsonNode node) {
    return content.contentPresent(node);
  }

  public IssuePage issuesPage(JsonNode data, int requestedPageSize) {
    return issues.issuesPage(data, requestedPageSize);
  }

  public PullPage pullsPage(JsonNode data, int requestedPageSize) {
    return issues.pullsPage(data, requestedPageSize);
  }

  public ReleasePage releasesPage(JsonNode data, int requestedPageSize) {
    return content.releasesPage(data, requestedPageSize);
  }

  public RepositoryPage repositoriesPage(JsonNode data, int requestedPageSize) {
    return repositories.repositoriesPage(data, requestedPageSize);
  }

  public List<RepositoryObservation> ownedRepositories(RepositoryPage page, String ownerLogin) {
    return repositories.ownedRepositories(page, ownerLogin);
  }

  public TrafficSeries views(JsonNode root) {
    return trafficSearch.views(root);
  }

  public TrafficSeries clones(JsonNode root) {
    return trafficSearch.clones(root);
  }

  /**
   * Maps GitHub {@code GET /repos/{owner}/{repo}/languages} JSON object into a typed breakdown.
   * Empty object → successful empty observation.
   */
  public LanguageBreakdown languages(JsonNode root) {
    requireLanguagesObject(root);
    if (root.isEmpty()) {
      return LanguageBreakdown.empty();
    }
    Map<String, Long> bytes = new LinkedHashMap<>();
    for (Map.Entry<String, JsonNode> field : root.properties()) {
      bytes.put(field.getKey(), requireNonNegativeIntegralBytes(field));
    }
    return new LanguageBreakdown(bytes);
  }

  private static void requireLanguagesObject(JsonNode root) {
    if (root == null || root.isNull() || !root.isObject()) {
      throw new IllegalArgumentException("languages payload must be a JSON object");
    }
  }

  private static long requireNonNegativeIntegralBytes(Map.Entry<String, JsonNode> field) {
    JsonNode value = field.getValue();
    if (value == null || !value.isIntegralNumber()) {
      throw new IllegalArgumentException("language bytes must be integers: " + field.getKey());
    }
    long amount = value.asLong();
    if (amount < 0) {
      throw new IllegalArgumentException("language bytes must not be negative: " + field.getKey());
    }
    return amount;
  }

  public PopularSources referrers(JsonNode data) {
    return trafficSearch.referrers(data);
  }

  public PopularSources popularPaths(JsonNode data) {
    return trafficSearch.popularPaths(data);
  }

  public SearchObservation search(JsonNode data, String trackedGithubId) {
    return trafficSearch.search(data, trackedGithubId);
  }
}
