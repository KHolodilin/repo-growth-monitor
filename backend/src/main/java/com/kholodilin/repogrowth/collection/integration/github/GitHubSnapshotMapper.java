package com.kholodilin.repogrowth.collection.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.events.model.ActivityActor;
import com.kholodilin.repogrowth.events.model.ActivityContributor;
import com.kholodilin.repogrowth.events.model.ActivityIssue;
import com.kholodilin.repogrowth.events.model.ActivityPull;
import com.kholodilin.repogrowth.events.model.ActivityRelease;
import com.kholodilin.repogrowth.events.model.ActivityRepository;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Maps GitHub-shaped collector snapshot metadata JSON into typed observations. */
@Component
public class GitHubSnapshotMapper {
  private final JsonMapper json;

  public GitHubSnapshotMapper(JsonMapper json) {
    this.json = json;
  }

  public <T> T read(Snapshot snapshot, String key, Class<T> type) {
    String raw = snapshot.metadata().get(key);
    return raw == null ? null : json.readValue(raw, type);
  }

  public <T> List<T> list(Snapshot snapshot, String key, Class<T> type) {
    String raw = snapshot.metadata().get(key);
    if (raw == null) return List.of();
    var array = json.readTree(raw);
    List<T> values = new ArrayList<>();
    for (var value : array) values.add(json.treeToValue(value, type));
    return values;
  }

  public Instant latestCommitAt(Snapshot snapshot, String key) {
    var items = list(snapshot, key, GitHubCommitResponse.class);
    return items.isEmpty() ? null : items.getFirst().committedAt();
  }

  public SocialPreviewObservation socialPreview(Snapshot snapshot) {
    String raw = snapshot.metadata().get("socialPreview");
    if (raw == null) return new SocialPreviewObservation(null, null);
    JsonNode preview = json.readTree(raw);
    Boolean custom =
        preview.hasNonNull("usesCustomOpenGraphImage")
            ? preview.get("usesCustomOpenGraphImage").asBoolean()
            : null;
    String url =
        preview.hasNonNull("openGraphImageUrl") ? preview.get("openGraphImageUrl").asText() : null;
    return new SocialPreviewObservation(custom, url);
  }

  public SearchSnapshotObservation search(Snapshot snapshot) {
    var raw = json.readTree(snapshot.metadata().getOrDefault("search", "{\"items\":[]}"));
    List<GitHubSearchItem> items = new ArrayList<>();
    boolean allKnownPublic = true;
    for (var value : raw.path("items")) {
      items.add(json.treeToValue(value, GitHubSearchItem.class));
      if (!value.hasNonNull("private")
          || !value.get("private").isBoolean()
          || value.get("private").asBoolean()) allKnownPublic = false;
    }
    return new SearchSnapshotObservation(List.copyOf(items), allKnownPublic);
  }

  /** Maps wire GitHub DTOs from a collector snapshot into a plain events-model activity view. */
  public GitHubActivitySnapshot activitySnapshot(Snapshot snapshot) {
    GitHubRepositoryResponse remote =
        java.util.Objects.requireNonNull(
            read(snapshot, "repository", GitHubRepositoryResponse.class));
    GitHubReadmeResponse readme = read(snapshot, "readme", GitHubReadmeResponse.class);
    SocialPreviewObservation preview = socialPreview(snapshot);
    return new GitHubActivitySnapshot(
        toRepository(remote),
        readme == null ? null : readme.decodedText(),
        readme == null ? null : readme.sha(),
        latestCommitAt(snapshot, "readmeCommits"),
        list(snapshot, "issues", GitHubIssueItem.class).stream().map(this::toIssue).toList(),
        list(snapshot, "pulls", GitHubPullItem.class).stream().map(this::toPull).toList(),
        list(snapshot, "releases", GitHubReleaseItem.class).stream().map(this::toRelease).toList(),
        list(snapshot, "contributors", GitHubContributorItem.class).stream()
            .map(this::toContributor)
            .toList(),
        preview.usesCustomOpenGraphImage(),
        preview.openGraphImageUrl());
  }

  public static ActivityRepository toRepository(GitHubRepositoryResponse remote) {
    return new ActivityRepository(
        remote.description(),
        remote.htmlUrl(),
        remote.updatedAt(),
        remote.topicsOrEmpty(),
        remote.homepage(),
        remote.stargazersCount(),
        remote.forksCount());
  }

  private ActivityIssue toIssue(GitHubIssueItem issue) {
    return new ActivityIssue(
        issue.id(),
        issue.title(),
        issue.state(),
        issue.htmlUrl(),
        issue.createdAt(),
        toActor(issue.user()),
        issue.pullRequestIssue(),
        issue.hasGoodFirstIssueLabel());
  }

  private ActivityPull toPull(GitHubPullItem pull) {
    return new ActivityPull(
        pull.id(),
        pull.title(),
        pull.htmlUrl(),
        pull.createdAt(),
        pull.mergedAt(),
        toActor(pull.user()),
        Boolean.TRUE.equals(pull.merged()));
  }

  private ActivityRelease toRelease(GitHubReleaseItem release) {
    return new ActivityRelease(
        release.id(),
        release.draft(),
        release.tagName(),
        release.name(),
        release.htmlUrl(),
        release.publishedAt(),
        release.createdAt());
  }

  private ActivityContributor toContributor(GitHubContributorItem contributor) {
    return new ActivityContributor(contributor.login(), contributor.type());
  }

  private static ActivityActor toActor(GitHubOwnerResponse user) {
    return user == null ? null : new ActivityActor(user.login(), user.type());
  }
}
