package com.kholodilin.repogrowth.collection.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GitHubSnapshotMapperTest {

  GitHubSnapshotMapper mapper;

  @BeforeEach
  void setUp() {
    mapper = new GitHubSnapshotMapper(JsonMapper.builder().build());
  }

  @Test
  void socialPreviewHandlesMissingPartialAndPresentFields() {
    assertThat(mapper.socialPreview(snapshot(Map.of())).usesCustomOpenGraphImage()).isNull();
    assertThat(mapper.socialPreview(snapshot(Map.of("socialPreview", "{}"))))
        .isEqualTo(new SocialPreviewObservation(null, null));
    assertThat(
            mapper.socialPreview(
                snapshot(
                    Map.of(
                        "socialPreview",
                        "{\"usesCustomOpenGraphImage\":true,\"openGraphImageUrl\":\"https://img\"}"))))
        .isEqualTo(new SocialPreviewObservation(true, "https://img"));
  }

  @Test
  void activitySnapshotMapsIssuesPullsReleasesAndContributors() {
    String repository =
        """
        {"id":1,"name":"demo","full_name":"acme/demo","description":"demo",
         "private":false,"fork":false,"archived":false,"html_url":"https://github.com/acme/demo",
         "updated_at":"2026-01-02T00:00:00Z","created_at":"2025-01-01T00:00:00Z",
         "pushed_at":"2026-01-01T00:00:00Z","stargazers_count":3,"forks_count":1,
         "open_issues_count":0,"topics":["java"],"homepage":"https://example.com",
         "owner":{"id":9,"login":"acme","type":"Organization"}}
        """;
    String readme =
        """
        {"sha":"abc","content":"SGVsbG8=","encoding":"base64","name":"README.md"}
        """;
    String issues =
        """
        [{"id":11,"number":1,"title":"Bug","state":"open","html_url":"https://i/1",
          "created_at":"2026-01-01T00:00:00Z",
          "user":{"id":2,"login":"alice","type":"User"},
          "labels":[{"name":"good first issue"}],"pull_request":null},
         {"id":12,"number":2,"title":"PR as issue","state":"open","html_url":"https://i/2",
          "created_at":"2026-01-01T00:00:00Z","user":null,"labels":[],
          "pull_request":{"url":"https://api"}}]
        """;
    String pulls =
        """
        [{"id":21,"number":3,"title":"Fix","state":"closed","merged":true,
          "html_url":"https://p/3","created_at":"2026-01-01T01:00:00Z",
          "merged_at":"2026-01-01T02:00:00Z",
          "user":{"id":3,"login":"bob","type":"User"}}]
        """;
    String releases =
        """
        [{"id":31,"draft":false,"tag_name":"v1","name":"One",
          "html_url":"https://r/1","published_at":"2026-01-03T00:00:00Z",
          "created_at":"2026-01-03T00:00:00Z"}]
        """;
    String contributors = "[{\"login\":\"carol\",\"type\":\"User\",\"name\":\"Carol\"}]";
    String commits =
        """
        [{"commit":{"committer":{"date":"2026-01-04T00:00:00Z"},"author":{"date":"2026-01-03T00:00:00Z"}}}]
        """;
    String preview =
        "{\"usesCustomOpenGraphImage\":false,\"openGraphImageUrl\":\"https://generated\"}";

    Snapshot snap =
        snapshot(
            Map.of(
                "repository", repository,
                "readme", readme,
                "issues", issues,
                "pulls", pulls,
                "releases", releases,
                "contributors", contributors,
                "readmeCommits", commits,
                "socialPreview", preview));

    GitHubActivitySnapshot activity = mapper.activitySnapshot(snap);
    assertThat(activity.repository().description()).isEqualTo("demo");
    assertThat(activity.readmeText()).isEqualTo("Hello");
    assertThat(activity.readmeSha()).isEqualTo("abc");
    assertThat(activity.readmeCommittedAt()).isEqualTo(Instant.parse("2026-01-04T00:00:00Z"));
    assertThat(activity.issues()).hasSize(2);
    assertThat(activity.issues().getFirst().hasGoodFirstIssueLabel()).isTrue();
    assertThat(activity.issues().get(1).pullRequestIssue()).isTrue();
    assertThat(activity.issues().get(1).user()).isNull();
    assertThat(activity.pulls()).hasSize(1);
    assertThat(activity.pulls().getFirst().mergedPull()).isTrue();
    assertThat(activity.releases()).hasSize(1);
    assertThat(activity.releases().getFirst().tagName()).isEqualTo("v1");
    assertThat(activity.contributors()).extracting(c -> c.login()).containsExactly("carol");
    assertThat(activity.customSocialPreview()).isFalse();
  }

  @Test
  void searchObservationTracksPrivateFlags() {
    Snapshot allPublic =
        snapshot(
            Map.of(
                "search",
                "{\"items\":[{\"id\":1,\"full_name\":\"a/b\",\"private\":false,\"stargazers_count\":1,\"forks_count\":0}]}"));
    assertThat(mapper.search(allPublic).allKnownPublic()).isTrue();

    Snapshot mixed =
        snapshot(
            Map.of(
                "search",
                "{\"items\":[{\"id\":1,\"full_name\":\"a/b\",\"private\":true,\"stargazers_count\":1,\"forks_count\":0}]}"));
    assertThat(mapper.search(mixed).allKnownPublic()).isFalse();

    Snapshot missingFlag =
        snapshot(
            Map.of(
                "search",
                "{\"items\":[{\"id\":1,\"full_name\":\"a/b\",\"stargazers_count\":1,\"forks_count\":0}]}"));
    assertThat(mapper.search(missingFlag).allKnownPublic()).isFalse();
  }

  @Test
  void readAndListHandleMissingKeys() {
    Snapshot empty = snapshot(Map.of());
    assertThat(mapper.read(empty, "repository", GitHubRepositoryResponse.class)).isNull();
    assertThat(mapper.list(empty, "issues", GitHubIssueItem.class)).isEmpty();
    assertThat(mapper.latestCommitAt(empty, "readmeCommits")).isNull();
  }

  @Test
  void releaseItemHelpersCoverDisplayAndTimestamp() {
    GitHubReleaseItem named =
        new GitHubReleaseItem(
            1L,
            false,
            "v1",
            "Release One",
            "https://r",
            Instant.parse("2026-01-01T00:00:00Z"),
            Instant.parse("2025-12-31T00:00:00Z"));
    assertThat(named.displayName()).isEqualTo("Release One");
    assertThat(named.timestamp()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));

    GitHubReleaseItem tagOnly =
        new GitHubReleaseItem(
            2L, false, "v2", "  ", "https://r", null, Instant.parse("2026-02-01T00:00:00Z"));
    assertThat(tagOnly.displayName()).isEqualTo("v2");
    assertThat(tagOnly.timestamp()).isEqualTo(Instant.parse("2026-02-01T00:00:00Z"));

    GitHubReleaseItem blank = new GitHubReleaseItem(3L, true, " ", null, "https://r", null, null);
    assertThat(blank.displayName()).isEqualTo("Release");
    assertThat(blank.timestamp()).isNull();
  }

  private static Snapshot snapshot(Map<String, String> metadata) {
    return new Snapshot(
        Instant.parse("2026-01-01T00:00:00Z"),
        true,
        Map.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        metadata,
        List.of());
  }
}
