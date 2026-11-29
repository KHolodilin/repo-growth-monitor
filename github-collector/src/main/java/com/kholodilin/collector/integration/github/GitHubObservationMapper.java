package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.Base64;
import tools.jackson.databind.JsonNode;

/**
 * Converts GitHub {@link JsonNode} responses into typed observation models. No HTTP, queue,
 * checkpoint, service or repository access. Does not expose GitHub wire JSON to Snapshot.
 */
public final class GitHubObservationMapper {

  public RepositoryObservation repository(JsonNode remote) {
    requireObject(remote);
    Long watchers =
        remote.hasNonNull("subscribers_count")
            ? requiredNonNegativeLong(remote, "subscribers_count")
            : null;
    JsonNode ownerNode = remote.get("owner");
    RepositoryObservation.OwnerObservation owner = null;
    if (ownerNode != null && !ownerNode.isNull()) {
      requireObject(ownerNode);
      owner =
          new RepositoryObservation.OwnerObservation(
              requiredGithubId(ownerNode, "id"),
              requiredText(ownerNode, "login"),
              optionalText(ownerNode, "type"),
              optionalText(ownerNode, "avatar_url"),
              optionalText(ownerNode, "html_url"));
    }
    List<String> topics = new ArrayList<>();
    if (remote.has("topics") && remote.get("topics").isArray()) {
      for (JsonNode topic : remote.get("topics")) {
        if (topic != null && topic.isString() && !topic.asText().isBlank())
          topics.add(topic.asText().trim());
      }
    }
    String licenseKey = null;
    if (remote.hasNonNull("license") && remote.get("license").isObject()) {
      licenseKey = optionalText(remote.get("license"), "key");
    }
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
        owner,
        topics,
        optionalText(remote, "homepage"),
        licenseKey);
  }

  public ContributorPage contributors(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<ContributorPage.ContributorEntry> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(
          new ContributorPage.ContributorEntry(
              optionalContributorLogin(row), optionalText(row, "type")));
    }
    return new ContributorPage(items, array.size() == requestedPageSize);
  }

  public ContributorTotal contributorTotal(JsonNode count) {
    requireObject(count);
    return new ContributorTotal(requiredNonNegativeLong(count, "total"));
  }

  public ReadmeObservation readme(JsonNode node) {
    if (isAbsentJson(node)) return ReadmeObservation.absent();
    requireObject(node);
    String encoding = optionalText(node, "encoding");
    String content = optionalText(node, "content");
    String text = decodeContent(content, encoding);
    return ReadmeObservation.of(optionalText(node, "name"), optionalText(node, "sha"), text);
  }

  public CommunityFilesObservation community(JsonNode node) {
    if (isAbsentJson(node)) return CommunityFilesObservation.absent();
    requireObject(node);
    JsonNode files = node.get("files");
    if (files == null || files.isNull())
      return new CommunityFilesObservation(true, false, false, false, false, false, false);
    requireObject(files);
    return new CommunityFilesObservation(
        true,
        present(files.get("readme")),
        present(files.get("license")),
        present(files.get("code_of_conduct")) || present(files.get("code_of_conduct_file")),
        present(files.get("contributing")),
        present(files.get("issue_template")),
        present(files.get("pull_request_template")));
  }

  public CommitObservation commits(JsonNode node) {
    if (isAbsentJson(node)) return CommitObservation.absent();
    JsonNode array = node.isArray() ? node : requireArrayNode(node);
    List<Instant> dates = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      Instant at = commitInstant(row);
      if (at != null) dates.add(at);
    }
    Instant latest = dates.isEmpty() ? null : dates.getFirst();
    return new CommitObservation(true, latest, dates);
  }

  public ReleaseObservation release(JsonNode node) {
    if (isAbsentJson(node)) return ReleaseObservation.absent();
    requireObject(node);
    return new ReleaseObservation(
        true,
        Long.parseLong(requiredGithubId(node, "id")),
        optionalBoolean(node, "draft", false),
        optionalText(node, "tag_name"),
        optionalText(node, "name"),
        optionalText(node, "html_url"),
        optionalInstant(node, "published_at"),
        optionalInstant(node, "created_at"));
  }

  public SocialPreview socialPreview(JsonNode preview) {
    if (isAbsentJson(preview) || preview.hasNonNull("errors")) return SocialPreview.unused();
    requireObject(preview);
    JsonNode repository = preview.path("data").path("repository");
    if (repository.isMissingNode() || repository.isNull()) return SocialPreview.unused();
    requireObject(repository);
    Boolean custom =
        repository.hasNonNull("usesCustomOpenGraphImage")
                && repository.get("usesCustomOpenGraphImage").isBoolean()
            ? repository.get("usesCustomOpenGraphImage").asBoolean()
            : null;
    String url =
        repository.hasNonNull("openGraphImageUrl") && repository.get("openGraphImageUrl").isString()
            ? repository.get("openGraphImageUrl").asText()
            : null;
    return new SocialPreview(true, custom, url);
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
    if (isAbsentJson(node)) return false;
    if (!node.isObject()
        || !node.hasNonNull("exists")
        || !node.get("exists").isBoolean()
        || !node.get("exists").asBoolean()) throw new IncompleteObservationException();
    return true;
  }

  public IssuePage issuesPage(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<IssueObservation> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(issue(row));
    }
    return new IssuePage(items, array.size() == requestedPageSize);
  }

  public PullPage pullsPage(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<PullObservation> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(pull(row));
    }
    return new PullPage(items, array.size() == requestedPageSize);
  }

  public ReleasePage releasesPage(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<ReleaseObservation> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(release(row));
    }
    return new ReleasePage(items, array.size() == requestedPageSize);
  }

  public RepositoryPage repositoriesPage(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<RepositoryObservation> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(repository(row));
    }
    return new RepositoryPage(items, array.size() == requestedPageSize);
  }

  public List<RepositoryObservation> ownedRepositories(RepositoryPage page, String ownerLogin) {
    List<RepositoryObservation> owned = new ArrayList<>();
    for (RepositoryObservation item : page.items()) {
      if (item.owner() != null && item.owner().login().equalsIgnoreCase(ownerLogin))
        owned.add(item);
    }
    return List.copyOf(owned);
  }

  public TrafficSeries views(JsonNode root) {
    return trafficSeries(root, "views");
  }

  public TrafficSeries clones(JsonNode root) {
    return trafficSeries(root, "clones");
  }

  public PopularSources referrers(JsonNode data) {
    return popular(data, "referrer");
  }

  public PopularSources popularPaths(JsonNode data) {
    return popular(data, "path");
  }

  public SearchObservation search(JsonNode data, String trackedGithubId) {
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
      if (id.equals(trackedGithubId)) position = rank;
      PrivateVisibility visibility = privateVisibility(row);
      boolean knownPublic = visibility == PrivateVisibility.PUBLIC;
      if (!knownPublic) allPublic = false;
      String ownerLogin = "";
      if (row.hasNonNull("owner") && row.get("owner").isObject()) {
        String login = optionalText(row.get("owner"), "login");
        ownerLogin = login == null ? "" : login;
      }
      items.add(
          new SearchObservation.Hit(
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
              knownPublic));
      rank++;
    }
    return new SearchObservation(total, incomplete, items, position, allPublic);
  }

  private IssueObservation issue(JsonNode row) {
    String actorLogin = null;
    String actorType = null;
    if (row.hasNonNull("user") && row.get("user").isObject()) {
      actorLogin = optionalText(row.get("user"), "login");
      actorType = optionalText(row.get("user"), "type");
    }
    boolean goodFirst = false;
    if (row.has("labels") && row.get("labels").isArray()) {
      for (JsonNode label : row.get("labels")) {
        if (label != null
            && label.isObject()
            && label.hasNonNull("name")
            && label.get("name").isString()
            && "good first issue".equalsIgnoreCase(label.get("name").asText().trim())) {
          goodFirst = true;
          break;
        }
      }
    }
    return new IssueObservation(
        Long.parseLong(requiredGithubId(row, "id")),
        optionalText(row, "title") == null ? "" : optionalText(row, "title"),
        optionalText(row, "state"),
        optionalText(row, "html_url"),
        optionalInstant(row, "created_at"),
        actorLogin,
        actorType,
        row.has("pull_request") && !row.get("pull_request").isNull(),
        goodFirst);
  }

  private PullObservation pull(JsonNode row) {
    String actorLogin = null;
    String actorType = null;
    if (row.hasNonNull("user") && row.get("user").isObject()) {
      actorLogin = optionalText(row.get("user"), "login");
      actorType = optionalText(row.get("user"), "type");
    }
    Instant mergedAt = optionalInstant(row, "merged_at");
    boolean merged = optionalBoolean(row, "merged", false) || mergedAt != null;
    return new PullObservation(
        Long.parseLong(requiredGithubId(row, "id")),
        optionalText(row, "title") == null ? "" : optionalText(row, "title"),
        optionalText(row, "html_url"),
        optionalInstant(row, "created_at"),
        mergedAt,
        actorLogin,
        actorType,
        merged);
  }

  private TrafficSeries trafficSeries(JsonNode root, String arrayField) {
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

  private PopularSources popular(JsonNode data, String keyField) {
    JsonNode array = requireArrayNode(data);
    List<PopularSources.Entry> entries = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      String title =
          row.hasNonNull("title") && row.get("title").isString() ? row.get("title").asText() : null;
      if (row.has("title") && !row.get("title").isNull() && !row.get("title").isString())
        throw new IncompleteObservationException();
      entries.add(
          new PopularSources.Entry(
              requiredText(row, keyField),
              title,
              requiredNonNegativeLong(row, "count"),
              requiredNonNegativeLong(row, "uniques")));
    }
    return new PopularSources(entries);
  }

  private static String decodeContent(String content, String encoding) {
    if (content == null || content.isBlank()) return "";
    if (encoding == null || encoding.isBlank() || "utf-8".equalsIgnoreCase(encoding))
      return content;
    if ("base64".equalsIgnoreCase(encoding)) {
      byte[] decoded = Base64.getMimeDecoder().decode(content);
      return new String(decoded, StandardCharsets.UTF_8);
    }
    return content;
  }

  private static Instant commitInstant(JsonNode row) {
    JsonNode commit = row.get("commit");
    if (commit == null || !commit.isObject()) return null;
    Instant committer = nestedInstant(commit, "committer");
    if (committer != null) return committer;
    return nestedInstant(commit, "author");
  }

  private static Instant nestedInstant(JsonNode commit, String field) {
    JsonNode user = commit.get(field);
    if (user == null || !user.isObject() || !user.hasNonNull("date")) return null;
    JsonNode date = user.get("date");
    if (!date.isString()) return null;
    try {
      return Instant.parse(date.asText());
    } catch (DateTimeParseException error) {
      throw new IncompleteObservationException();
    }
  }

  private static void requirePositivePageSize(int requestedPageSize) {
    if (requestedPageSize <= 0) throw new IncompleteObservationException();
  }

  private static boolean isAbsentJson(JsonNode node) {
    return node == null || node.isNull() || node.isMissingNode();
  }

  private static boolean present(JsonNode node) {
    return node != null && !node.isNull() && !node.isMissingNode();
  }

  private static void requireObject(JsonNode node) {
    if (isAbsentJson(node) || !node.isObject()) throw new IncompleteObservationException();
  }

  private static JsonNode requireArrayNode(JsonNode node) {
    if (isAbsentJson(node) || !node.isArray()) throw new IncompleteObservationException();
    return node;
  }

  private static JsonNode requiredArray(JsonNode node, String field) {
    if (node == null || !node.has(field)) throw new IncompleteObservationException();
    JsonNode value = node.get(field);
    if (value == null || value.isNull() || !value.isArray())
      throw new IncompleteObservationException();
    return value;
  }

  private static String requiredText(JsonNode node, String field) {
    if (node == null || !node.hasNonNull(field)) throw new IncompleteObservationException();
    JsonNode value = node.get(field);
    if (!value.isString()) throw new IncompleteObservationException();
    String text = value.asText().trim();
    if (text.isBlank()) throw new IncompleteObservationException();
    return text;
  }

  private static String optionalText(JsonNode node, String field) {
    if (node == null || !node.has(field) || node.get(field).isNull()) return null;
    JsonNode value = node.get(field);
    if (!value.isString()) throw new IncompleteObservationException();
    String text = value.asText();
    return text.isBlank() ? null : text;
  }

  private static boolean requiredBoolean(JsonNode node, String field) {
    if (node == null || !node.hasNonNull(field) || !node.get(field).isBoolean())
      throw new IncompleteObservationException();
    return node.get(field).asBoolean();
  }

  private static boolean optionalBoolean(JsonNode node, String field, boolean fallback) {
    if (node == null || !node.has(field) || node.get(field).isNull()) return fallback;
    if (!node.get(field).isBoolean()) throw new IncompleteObservationException();
    return node.get(field).asBoolean();
  }

  private static Instant optionalInstant(JsonNode node, String field) {
    String text = optionalText(node, field);
    if (text == null) return null;
    try {
      return Instant.parse(text);
    } catch (DateTimeParseException error) {
      throw new IncompleteObservationException();
    }
  }

  private static String requiredGithubId(JsonNode node, String field) {
    if (node == null || !node.hasNonNull(field)) throw new IncompleteObservationException();
    JsonNode value = node.get(field);
    if (value.isIntegralNumber()) {
      if (!value.canConvertToLong()) throw new IncompleteObservationException();
      return Long.toString(value.asLong());
    }
    if (value.isString()) {
      String text = value.asText().trim();
      if (text.isBlank()) throw new IncompleteObservationException();
      return text;
    }
    throw new IncompleteObservationException();
  }

  private static long requiredNonNegativeLong(JsonNode node, String field) {
    if (node == null || !node.hasNonNull(field)) throw new IncompleteObservationException();
    JsonNode value = node.get(field);
    if (!value.isIntegralNumber() || !value.canConvertToLong())
      throw new IncompleteObservationException();
    long number = value.asLong();
    if (number < 0) throw new IncompleteObservationException();
    return number;
  }

  private static LocalDate requiredUtcDate(JsonNode node, String field) {
    String timestamp = requiredText(node, field);
    try {
      return Instant.parse(timestamp).atZone(ZoneOffset.UTC).toLocalDate();
    } catch (DateTimeParseException error) {
      throw new IncompleteObservationException();
    }
  }

  private static boolean optionalIncompleteResults(JsonNode data) {
    if (!data.has("incomplete_results")) return false;
    JsonNode value = data.get("incomplete_results");
    if (value == null || value.isNull() || !value.isBoolean())
      throw new IncompleteObservationException();
    return value.asBoolean();
  }

  private static PrivateVisibility privateVisibility(JsonNode row) {
    if (!row.has("private") || row.get("private").isNull()) return PrivateVisibility.UNKNOWN;
    JsonNode value = row.get("private");
    if (!value.isBoolean()) return PrivateVisibility.UNKNOWN;
    return value.asBoolean() ? PrivateVisibility.PRIVATE : PrivateVisibility.PUBLIC;
  }

  private enum PrivateVisibility {
    PUBLIC,
    PRIVATE,
    UNKNOWN
  }

  private static String optionalContributorLogin(JsonNode row) {
    if (!row.has("login") || row.get("login").isNull()) return null;
    JsonNode login = row.get("login");
    if (!login.isString()) throw new IncompleteObservationException();
    String text = login.asText().trim();
    return text.isBlank() ? null : text;
  }
}
