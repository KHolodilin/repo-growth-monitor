package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.*;
import java.time.LocalDate;
import java.util.AbstractMap;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

class GitHubObservationMapperTest {
  JsonMapper json = JsonMapper.builder().build();
  GitHubObservationMapper mapper =
      new GitHubObservationMapper(
          new RepositoryObservationMapping(),
          new IssuePullObservationMapping(),
          new ContentObservationMapping(),
          new TrafficSearchObservationMapping());

  private static String minimalRepo(
      long id, long stars, long forks, Long watchers, String extraFields) {
    String watchersField = watchers == null ? "" : ",\"subscribers_count\":" + watchers;
    String extra = extraFields == null || extraFields.isBlank() ? "" : "," + extraFields;
    return """
    {"id":%d,"name":"repo","full_name":"owner/repo","private":false,"fork":false,"archived":false,"stargazers_count":%d,"forks_count":%d,"open_issues_count":0%s%s}
    """
        .formatted(id, stars, forks, watchersField, extra);
  }

  @Test
  void repositoryMapsRequiredCountsAndTypedFields() {
    JsonNode remote = json.readTree(minimalRepo(202, 3, 1, 2L, "\"extra\":\"kept\""));

    RepositoryObservation observation = mapper.repository(remote);

    assertThat(observation.stars()).isEqualTo(3);
    assertThat(observation.forks()).isEqualTo(1);
    assertThat(observation.watchers()).isEqualTo(2);
    assertThat(observation.githubId()).isEqualTo("202");
    assertThat(observation.fullName()).isEqualTo("owner/repo");
  }

  @Test
  void repositoryAllowsMissingWatchersButRejectsMissingStars() {
    assertThat(mapper.repository(json.readTree(minimalRepo(1, 1, 0, null, null))).watchers())
        .isNull();
    assertThatThrownBy(() ->
            mapper.repository(
                json.readTree(
                    "{\"forks_count\":0,\"subscribers_count\":1,\"id\":1,\"name\":\"r\",\"full_name\":\"o/r\",\"private\":false,\"fork\":false,\"archived\":false,\"open_issues_count\":0}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.repository(
                json.readTree(
                    "{\"forks_count\":0,\"subscribers_count\":1,\"id\":1,\"name\":\"r\",\"full_name\":\"o/r\",\"private\":false,\"fork\":false,\"archived\":false,\"open_issues_count\":0}")))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void repositoryRejectsNullNegativeNonIntegralAndOutOfLongCounts() {
    String baseFields =
        "\"id\":1,\"name\":\"repo\",\"full_name\":\"owner/repo\",\"private\":false,\"fork\":false,\"archived\":false,\"forks_count\":0,\"subscribers_count\":0,\"open_issues_count\":0";
    assertThatThrownBy(() ->
            mapper.repository(
                json.readTree("{%s,\"stargazers_count\":null}".formatted(baseFields))))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.repository(json.readTree("{%s,\"stargazers_count\":-1}".formatted(baseFields))))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.repository(json.readTree("{%s,\"stargazers_count\":1.5}".formatted(baseFields))))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.repository(
                json.readTree(
                    "{%s,\"stargazers_count\":9223372036854775808}".formatted(baseFields))))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void contributorsPreserveAnonymousLoginAndEmptyArray() {
    ContributorPage empty = mapper.contributors(json.readTree("[]"), 100);
    assertThat(empty.items()).isEmpty();
    assertThat(empty.hasNext()).isFalse();

    ContributorPage page =
        mapper.contributors(json.readTree("[{\"login\":\"a\"},{\"login\":\"  \"},{}]"), 100);
    assertThat(page.items())
        .extracting(ContributorPage.ContributorEntry::login)
        .containsExactly("a", null, null);
    assertThat(page.hasNext()).isFalse();
  }

  @Test
  void contributorsHasNextUsesRequestedPageSizeNotHardcodedHundred() {
    assertThat(
            mapper
                .contributors(json.readTree("[{\"login\":\"a\"},{\"login\":\"b\"}]"), 2)
                .hasNext())
        .isTrue();
    assertThat(mapper.contributors(json.readTree("[{\"login\":\"a\"}]"), 2).hasNext()).isFalse();
    assertThatThrownBy(() -> mapper.contributors(json.readTree("[]"), 0))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.contributors(json.readTree("[]"), -1))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.contributors(json.readTree("{\"login\":\"a\"}"), 10))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.contributors(json.readTree("[{\"login\":1}]"), 10))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void contributorTotalRequiresNonNegativeIntegralTotal() {
    assertThat(mapper.contributorTotal(json.readTree("{\"total\":0}")).total()).isZero();
    assertThatThrownBy(() -> mapper.contributorTotal(json.readTree("{}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.contributorTotal(json.readTree("{\"total\":-2}")))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void readmeDistinguishesAbsentNullAndNamedPayload() {
    assertThat(mapper.readme(null).present()).isFalse();
    assertThat(mapper.readme(json.readTree("null")).present()).isFalse();
    assertThat(mapper.readme(MissingNode.getInstance()).present()).isFalse();

    ReadmeObservation named = mapper.readme(json.readTree("{\"name\":\"README.md\",\"size\":1}"));
    assertThat(named.present()).isTrue();
    assertThat(named.name()).isEqualTo("README.md");

    ReadmeObservation unnamed = mapper.readme(json.readTree("{\"content\":\"x\"}"));
    assertThat(unnamed.present()).isTrue();
    assertThat(unnamed.name()).isNull();
  }

  @Test
  void readmeDecodesBase64AndTreatsBlankContentAsEmpty() {
    ReadmeObservation blank =
        mapper.readme(
            json.readTree("{\"name\":\"README.md\",\"content\":\"\",\"encoding\":\"base64\"}"));
    assertThat(blank.present()).isTrue();
    assertThat(blank.text()).isEmpty();

    ReadmeObservation utf8 =
        mapper.readme(
            json.readTree("{\"name\":\"README.md\",\"content\":\"hello\",\"encoding\":\"utf-8\"}"));
    assertThat(utf8.text()).isEqualTo("hello");

    String encoded =
        java.util.Base64.getEncoder()
            .encodeToString("typed-readme".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    ReadmeObservation decoded =
        mapper.readme(
            json.readTree(
                "{\"name\":\"README.md\",\"content\":\"%s\",\"encoding\":\"base64\"}"
                    .formatted(encoded)));
    assertThat(decoded.text()).isEqualTo("typed-readme");

    ReadmeObservation unknownEncoding =
        mapper.readme(
            json.readTree(
                "{\"name\":\"README.md\",\"content\":\"plain\",\"encoding\":\"latin1\"}"));
    assertThat(unknownEncoding.text()).isEqualTo("plain");
  }

  @Test
  void socialPreviewUnusedOnErrorsMissingRepositoryOrNull() {
    assertThat(mapper.socialPreview(null).usable()).isFalse();
    assertThat(mapper.socialPreview(json.readTree("null")).usable()).isFalse();
    assertThat(mapper.socialPreview(json.readTree("{\"errors\":[{\"message\":\"x\"}]}")).usable())
        .isFalse();
    assertThat(mapper.socialPreview(json.readTree("{\"data\":{\"repository\":null}}")).usable())
        .isFalse();
    assertThat(mapper.socialPreview(json.readTree("{\"data\":{}}")).usable()).isFalse();

    SocialPreview usable =
        mapper.socialPreview(
            json.readTree(
                "{\"data\":{\"repository\":{\"usesCustomOpenGraphImage\":true,\"openGraphImageUrl\":\"https://x\"}}}"));
    assertThat(usable.usable()).isTrue();
    assertThat(usable.usesCustomOpenGraphImage()).isTrue();
    assertThat(usable.openGraphImageUrl()).isEqualTo("https://x");
  }

  @Test
  void viewsParsesUtcBucketsIncludingEmptyArrayAndIgnoresUnknownFields() {
    TrafficSeries series =
        mapper.views(
            json.readTree(
                "{\"count\":9,\"uniques\":3,\"views\":[{\"timestamp\":\"2026-11-01T00:00:00Z\",\"count\":0,\"uniques\":4,\"extra\":1}],\"ignored\":true}"));

    assertThat(series.buckets()).hasSize(1);
    assertThat(series.buckets().getFirst().date()).isEqualTo(LocalDate.of(2026, 11, 1));
    assertThat(series.buckets().getFirst().count()).isZero();
    assertThat(series.buckets().getFirst().uniques()).isEqualTo(4);
    assertThat(mapper.views(json.readTree("{\"views\":[]}")).buckets()).isEmpty();
    assertThat(mapper.clones(json.readTree("{\"clones\":[]}")).buckets()).isEmpty();
  }

  @Test
  void trafficRejectsMissingNullWrongTypeAndBadTimestamps() {
    assertThatThrownBy(() -> mapper.views(json.readTree("{}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.views(json.readTree("{\"views\":null}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.views(json.readTree("{\"views\":{}}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.views(json.readTree("[]")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.views(
                json.readTree(
                    "{\"views\":[{\"timestamp\":\"2026-11-01T00:00:00Z\",\"uniques\":1}]}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.views(
                json.readTree(
                    "{\"views\":[{\"timestamp\":\"2026-11-01T00:00:00Z\",\"count\":-1,\"uniques\":1}]}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.views(
                json.readTree(
                    "{\"views\":[{\"timestamp\":\"not-a-timestamp\",\"count\":1,\"uniques\":1}]}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.views(
                json.readTree("{\"views\":[{\"timestamp\":1,\"count\":1,\"uniques\":1}]}")))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void referrersAndPathsMapKeyTitleAndRejectNonArray() {
    PopularSources sources =
        mapper.referrers(
            json.readTree(
                "[{\"referrer\":\"github.com\",\"title\":\"GitHub\",\"count\":2,\"uniques\":1},{\"referrer\":\"x\",\"count\":0,\"uniques\":0}]"));

    assertThat(sources.entries()).hasSize(2);
    assertThat(sources.entries().getFirst().key()).isEqualTo("github.com");
    assertThat(sources.entries().getFirst().title()).isEqualTo("GitHub");
    assertThat(sources.entries().get(1).title()).isNull();
    assertThat(sources.entries().get(1).count()).isZero();

    assertThat(mapper.popularPaths(json.readTree("[]")).entries()).isEmpty();
    assertThatThrownBy(() -> mapper.popularPaths(json.readTree("{\"path\":\"/\"}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.referrers(
                json.readTree("[{\"referrer\":\"x\",\"title\":1,\"count\":1,\"uniques\":0}]")))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void searchTracksPositionPublicScopeIncompleteAndHits() {
    SearchObservation data =
        mapper.search(
            json.readTree(
                """
                {
                  "total_count": 2,
                  "incomplete_results": true,
                  "items": [
                    {"id": 101, "private": false, "full_name": "a/b", "stargazers_count": 1, "forks_count": 0},
                    {"id": "202", "private": false, "full_name": "owner/repo", "stargazers_count": 5, "forks_count": 1}
                  ]
                }
                """),
            "202");

    assertThat(data.totalCount()).isEqualTo(2);
    assertThat(data.incompleteResults()).isTrue();
    assertThat(data.trackedPosition()).isEqualTo(2);
    assertThat(data.allPublic()).isTrue();
    assertThat(data.items().get(1).fullName()).isEqualTo("owner/repo");
    assertThat(data.items().get(1).knownPublic()).isTrue();
  }

  @Test
  void searchTreatsMissingIncompleteAsFalseAndUnknownPrivateNeverConfirmsPublic() {
    SearchObservation missingIncomplete =
        mapper.search(
            json.readTree(
                "{\"total_count\":1,\"items\":[{\"id\":1,\"private\":false,\"full_name\":\"a/b\",\"stargazers_count\":0,\"forks_count\":0}]}"),
            "9");
    assertThat(missingIncomplete.incompleteResults()).isFalse();
    assertThat(missingIncomplete.trackedPosition()).isNull();

    SearchObservation privateHit =
        mapper.search(
            json.readTree(
                "{\"total_count\":1,\"incomplete_results\":false,\"items\":[{\"id\":1,\"private\":true,\"full_name\":\"a/b\",\"stargazers_count\":0,\"forks_count\":0}]}"),
            "1");
    assertThat(privateHit.allPublic()).isFalse();
    assertThat(privateHit.items().getFirst().knownPublic()).isFalse();

    SearchObservation missingPrivate =
        mapper.search(
            json.readTree(
                "{\"total_count\":1,\"items\":[{\"id\":1,\"full_name\":\"a/b\",\"stargazers_count\":0,\"forks_count\":0}]}"),
            "1");
    assertThat(missingPrivate.allPublic()).isFalse();
    assertThat(missingPrivate.items().getFirst().knownPublic()).isFalse();

    SearchObservation invalidPrivate =
        mapper.search(
            json.readTree(
                "{\"total_count\":1,\"items\":[{\"id\":1,\"private\":\"no\",\"full_name\":\"a/b\",\"stargazers_count\":0,\"forks_count\":0}]}"),
            "1");
    assertThat(invalidPrivate.allPublic()).isFalse();
    assertThat(invalidPrivate.items().getFirst().knownPublic()).isFalse();
  }

  @Test
  void searchRejectsCorruptRequiredFields() {
    assertThatThrownBy(
            () -> mapper.search(json.readTree("{\"incomplete_results\":false,\"items\":[]}"), "1"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.search(
                json.readTree("{\"total_count\":1,\"incomplete_results\":null,\"items\":[]}"), "1"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.search(
                json.readTree("{\"total_count\":1,\"incomplete_results\":\"yes\",\"items\":[]}"),
                "1"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.search(json.readTree("{\"total_count\":1}"), "1"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.search(
                json.readTree(
                    "{\"total_count\":1,\"items\":[{\"id\":1,\"full_name\":\"\",\"stargazers_count\":0,\"forks_count\":0}]}"),
                "1"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.search(
                json.readTree(
                    "{\"total_count\":1,\"items\":[{\"full_name\":\"a/b\",\"stargazers_count\":0,\"forks_count\":0}]}"),
                "1"))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void repositoriesPageUsesRequestedPageSizeAndOwnedFilter() {
    JsonNode array =
        json.readTree(
            """
            [
              {"id":1,"name":"a","full_name":"Owner/a","private":false,"fork":false,"archived":false,"stargazers_count":0,"forks_count":0,"open_issues_count":0,"owner":{"id":1,"login":"Owner"}},
              {"id":2,"name":"b","full_name":"other/b","private":false,"fork":false,"archived":false,"stargazers_count":0,"forks_count":0,"open_issues_count":0,"owner":{"id":2,"login":"other"}}
            ]
            """);
    RepositoryPage page = mapper.repositoriesPage(array, 10);
    assertThat(page.items()).hasSize(2);
    assertThat(page.hasNext()).isFalse();
    assertThat(mapper.repositoriesPage(array, 2).hasNext()).isTrue();
    assertThatThrownBy(() -> mapper.repositoriesPage(json.readTree("[]"), 0))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.repositoriesPage(json.readTree("{}"), 10))
        .isInstanceOf(IncompleteObservationException.class);

    assertThat(mapper.ownedRepositories(page, "owner"))
        .singleElement()
        .extracting(RepositoryObservation::githubId)
        .isEqualTo("1");
  }

  @Test
  void contentPresentAcceptsSourceMarkerAndRejectsMissingOrUnexpectedShapes() {
    assertThat(mapper.contentPresent(null)).isFalse();
    assertThat(mapper.contentPresent(json.readTree("null"))).isFalse();
    assertThat(mapper.contentPresent(MissingNode.getInstance())).isFalse();
    assertThat(mapper.contentPresent(json.readTree("{\"exists\":true}"))).isTrue();

    assertThatThrownBy(() -> mapper.contentPresent(json.readTree("{\"name\":\"SECURITY.md\"}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.contentPresent(json.readTree("{\"exists\":false}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.contentPresent(json.readTree("[]")))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void issuesPageMapsActorLabelsAndPullRequestFlag() {
    IssuePage page =
        mapper.issuesPage(
            json.readTree(
                """
                [{"id":9,"title":"Good","state":"open","html_url":"https://x","created_at":"2026-01-01T00:00:00Z",
                  "user":{"login":"alice","type":"User"},
                  "labels":[{"name":"good first issue"}],
                  "pull_request":{"url":"https://x/pr"}}]
                """),
            1);
    assertThat(page.hasNext()).isTrue();
    IssueObservation issue = page.items().getFirst();
    assertThat(issue.id()).isEqualTo(9L);
    assertThat(issue.actorLogin()).isEqualTo("alice");
    assertThat(issue.goodFirstIssue()).isTrue();
    assertThat(issue.pullRequest()).isTrue();
  }

  @Test
  void pullsPageTreatsMergedAtAsMerged() {
    PullPage page =
        mapper.pullsPage(
            json.readTree(
                """
                [{"id":3,"title":"PR","html_url":"https://x","created_at":"2026-01-01T00:00:00Z",
                  "merged_at":"2026-01-02T00:00:00Z","merged":false,
                  "user":{"login":"bob","type":"User"}}]
                """),
            10);
    PullObservation pull = page.items().getFirst();
    assertThat(pull.merged()).isTrue();
    assertThat(pull.actorLogin()).isEqualTo("bob");
    assertThat(page.hasNext()).isFalse();
  }

  @Test
  void communityAndReleaseMappingCoverPresentAndAbsentShapes() {
    assertThat(mapper.community(null).present()).isFalse();
    CommunityFilesObservation emptyFiles = mapper.community(json.readTree("{\"files\":null}"));
    assertThat(emptyFiles.present()).isTrue();
    assertThat(emptyFiles.hasReadme()).isFalse();

    CommunityFilesObservation files =
        mapper.community(
            json.readTree(
                "{\"files\":{\"readme\":{},\"license\":{},\"code_of_conduct\":{},\"contributing\":{},\"issue_template\":{},\"pull_request_template\":{}}}"));
    assertThat(files.hasLicense()).isTrue();
    assertThat(files.hasCodeOfConduct()).isTrue();
    CommunityFilesObservation codeOfConductFile =
        mapper.community(json.readTree("{\"files\":{\"code_of_conduct_file\":{}}}"));
    assertThat(codeOfConductFile.hasCodeOfConduct()).isTrue();

    assertThat(mapper.release(null).present()).isFalse();
    ReleaseObservation release =
        mapper.release(
            json.readTree(
                "{\"id\":7,\"draft\":false,\"tag_name\":\"v1\",\"name\":\"One\",\"html_url\":\"https://x\",\"published_at\":\"2026-01-01T00:00:00Z\",\"created_at\":\"2026-01-01T00:00:00Z\"}"));
    assertThat(release.present()).isTrue();
    assertThat(release.id()).isEqualTo(7L);
    assertThat(mapper.releasesPage(json.readTree("[" + releaseJson() + "]"), 1).hasNext()).isTrue();
  }

  @Test
  void commitsPreferCommitterThenAuthorAndRejectCorruptDates() {
    assertThat(mapper.commits(null).present()).isFalse();
    assertThat(mapper.commits(json.readTree("null")).present()).isFalse();
    assertThat(mapper.commits(json.readTree("[]")).committedAt()).isNull();

    CommitObservation committerWins =
        mapper.commits(
            json.readTree(
                """
                [
                  {"commit":{"committer":{"date":"2026-01-02T00:00:00Z"},"author":{"date":"2026-01-01T00:00:00Z"}}},
                  {"commit":{"author":{"date":"2025-12-31T00:00:00Z"}}},
                  {"sha":"no-commit"},
                  {"commit":null},
                  {"commit":{"committer":{"date":1}}},
                  {"commit":{"author":{}}}
                ]
                """));
    assertThat(committerWins.present()).isTrue();
    assertThat(committerWins.committedAt())
        .isEqualTo(java.time.Instant.parse("2026-01-02T00:00:00Z"));
    assertThat(committerWins.committedAts()).hasSize(2);

    assertThatThrownBy(() ->
            mapper.commits(
                json.readTree("[{\"commit\":{\"committer\":{\"date\":\"not-an-instant\"}}}]")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> mapper.commits(json.readTree("{\"commit\":{}}")))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void issuesPullsAndRepositoryScalarsCoverMissingActorsLabelsTopicsAndLicense() {
    IssuePage noActor =
        mapper.issuesPage(
            json.readTree("[{\"id\":1,\"title\":null,\"labels\":\"x\",\"pull_request\":null}]"),
            10);
    assertThat(noActor.items().getFirst().actorLogin()).isNull();
    assertThat(noActor.items().getFirst().title()).isEmpty();
    assertThat(noActor.items().getFirst().goodFirstIssue()).isFalse();
    assertThat(noActor.items().getFirst().pullRequest()).isFalse();

    IssuePage ignoredLabels =
        mapper.issuesPage(
            json.readTree(
                "[{\"id\":2,\"labels\":[null,{\"name\":1},{\"name\":\"bug\"},{\"name\":\" Good First Issue \"}]}]"),
            10);
    assertThat(ignoredLabels.items().getFirst().goodFirstIssue()).isTrue();

    PullPage unmerged = mapper.pullsPage(json.readTree("[{\"id\":3,\"merged\":false}]"), 10);
    assertThat(unmerged.items().getFirst().merged()).isFalse();
    assertThat(unmerged.items().getFirst().actorLogin()).isNull();

    RepositoryObservation repo =
        mapper.repository(
            json.readTree(
                """
                {
                  "id":9,"name":"repo","full_name":"owner/repo","private":false,"fork":false,"archived":false,
                  "stargazers_count":1,"forks_count":0,"open_issues_count":0,
                  "topics":[" java ", "", 1, null],"license":{"key":"mit"},
                  "owner":{"id":1,"login":"owner"}
                }
                """));
    assertThat(repo.topics()).containsExactly("java");
    assertThat(repo.licenseKey()).isEqualTo("mit");
    assertThat(
            mapper
                .repository(
                    json.readTree(
                        "{\"id\":9,\"name\":\"repo\",\"full_name\":\"owner/repo\",\"private\":false,\"fork\":false,\"archived\":false,\"stargazers_count\":1,\"forks_count\":0,\"open_issues_count\":0,\"license\":\"mit\"}"))
                .licenseKey())
        .isNull();

    assertThatThrownBy(() ->
            mapper.repository(
                json.readTree(
                    "{\"id\":9,\"name\":\"repo\",\"full_name\":\"owner/repo\",\"private\":\"no\",\"fork\":false,\"archived\":false,\"stargazers_count\":1,\"forks_count\":0,\"open_issues_count\":0}")))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() ->
            mapper.release(
                json.readTree(
                    "{\"id\":7,\"draft\":\"no\",\"tag_name\":\"v1\",\"published_at\":\"bad\"}")))
        .isInstanceOf(IncompleteObservationException.class);
    SocialPreview coerced =
        mapper.socialPreview(
            json.readTree(
                "{\"data\":{\"repository\":{\"usesCustomOpenGraphImage\":\"yes\",\"openGraphImageUrl\":1}}}"));
    assertThat(coerced.usable()).isTrue();
    assertThat(coerced.usesCustomOpenGraphImage()).isNull();
    assertThat(coerced.openGraphImageUrl()).isNull();
  }

  @Test
  void languagesMapsByteObjectsAndRejectsMalformedPayloads() {
    var breakdown = mapper.languages(json.readTree("{\"TypeScript\":12,\"Java\":0}"));
    assertThat(breakdown.bytesByLanguage())
        .containsEntry("TypeScript", 12L)
        .containsEntry("Java", 0L)
        .hasSize(2);
    assertThat(breakdown.entries()).hasSize(2);
    assertThat(breakdown.isEmpty()).isFalse();
    assertThat(mapper.languages(json.readTree("{}")).isEmpty()).isTrue();

    assertThatThrownBy(() -> mapper.languages(null)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> mapper.languages(json.readTree("null")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> mapper.languages(json.readTree("[]")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> mapper.languages(json.readTree("{\"Java\":null}")))
        .isInstanceOf(IllegalArgumentException.class);
    JsonNode missingValue = mock(JsonNode.class);
    when(missingValue.isNull()).thenReturn(false);
    when(missingValue.isObject()).thenReturn(true);
    when(missingValue.isEmpty()).thenReturn(false);
    Map.Entry<String, JsonNode> missingBytes = new AbstractMap.SimpleEntry<>("Java", null);
    when(missingValue.properties()).thenReturn(Set.of(missingBytes));
    assertThatThrownBy(() -> mapper.languages(missingValue))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("integers");
    assertThatThrownBy(() -> mapper.languages(json.readTree("{\"Java\":1.5}")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> mapper.languages(json.readTree("{\"Java\":-1}")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new LanguageBreakdown(Map.of(" ", 1L)))
        .isInstanceOf(IllegalArgumentException.class);
    HashMap<String, Long> nullLanguage = new HashMap<>();
    nullLanguage.put(null, 1L);
    assertThatThrownBy(() -> new LanguageBreakdown(nullLanguage))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new LanguageBreakdown(Map.of("Java", -1L)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new LanguageBreakdown(Collections.singletonMap("Java", null)))
        .isInstanceOf(IllegalArgumentException.class);
    var duplicate =
        new AbstractMap<String, Long>() {
          @Override
          public Set<Map.Entry<String, Long>> entrySet() {
            return Set.of(Map.entry("Java", 1L), Map.entry("Java", 2L));
          }
        };
    assertThatThrownBy(() -> new LanguageBreakdown(duplicate))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("duplicate language");
  }

  private static String releaseJson() {
    return "{\"id\":7,\"draft\":false,\"tag_name\":\"v1\",\"name\":\"One\",\"html_url\":\"https://x\",\"published_at\":\"2026-01-01T00:00:00Z\",\"created_at\":\"2026-01-01T00:00:00Z\"}";
  }
}
