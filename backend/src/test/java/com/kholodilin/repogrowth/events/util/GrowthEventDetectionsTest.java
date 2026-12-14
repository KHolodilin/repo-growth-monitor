package com.kholodilin.repogrowth.events.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.events.model.ActivityActor;
import com.kholodilin.repogrowth.events.model.ActivityContributor;
import com.kholodilin.repogrowth.events.model.ActivityIssue;
import com.kholodilin.repogrowth.events.model.ActivityPull;
import com.kholodilin.repogrowth.events.model.ActivityRelease;
import com.kholodilin.repogrowth.events.model.ActivityRepository;
import com.kholodilin.repogrowth.events.model.CandidateEvent;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import com.kholodilin.repogrowth.events.model.GrowthEventCatalog;
import com.kholodilin.repogrowth.events.model.GrowthEventState;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class GrowthEventDetectionsTest {

  private static final Instant NOW = Instant.parse("2026-08-31T12:00:00Z");

  @Test
  void firstCollectDoesNotEmitHistoricalDiscoverabilityEvents() {
    GitHubActivitySnapshot current =
        snapshot(
            repo("new description", List.of("java"), "https://example.com", 20, 1),
            "huge readme",
            List.of(),
            List.of(),
            List.of(),
            List.of());
    List<CandidateEvent> events =
        GrowthEventDetections.detect(GrowthEventState.empty(), current, "acme", NOW);
    assertThat(events)
        .extracting(CandidateEvent::type)
        .doesNotContain(
            GrowthEventCatalog.README_SIGNIFICANTLY_CHANGED,
            GrowthEventCatalog.DESCRIPTION_CHANGED,
            GrowthEventCatalog.RELEASE_PUBLISHED);
  }

  @Test
  void firstCollectCreatesFirstExternalContributorWhenObserved() {
    GitHubActivitySnapshot current =
        snapshot(
            repo("demo", List.of(), null, 1, 0),
            "readme",
            List.of(),
            List.of(),
            List.of(),
            List.of(new ActivityContributor("alice", "User")));
    List<CandidateEvent> events =
        GrowthEventDetections.detect(GrowthEventState.empty(), current, "acme", NOW);
    assertThat(events)
        .extracting(CandidateEvent::type)
        .containsExactly(GrowthEventCatalog.FIRST_EXTERNAL_CONTRIBUTOR);
  }

  @Test
  void discoverabilityEventsUseGithubTimestamps() {
    GrowthEventState previous =
        new GrowthEventState(
            true,
            "A".repeat(80),
            "old-sha",
            "old",
            List.of("java"),
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of("acme"),
            5,
            0,
            1,
            true,
            true,
            List.of(),
            List.of(),
            List.of(),
            Boolean.FALSE,
            null);
    Instant committed = Instant.parse("2026-09-21T18:00:00Z");
    Instant updated = Instant.parse("2026-09-21T19:00:00Z");
    GitHubActivitySnapshot current =
        snapshot(
            new ActivityRepository(
                "new", "https://github.com/acme/demo", updated, List.of("java"), null, 5, 0),
            "B".repeat(80),
            "new-sha",
            committed,
            List.of(),
            List.of(),
            List.of(),
            List.of());
    List<CandidateEvent> events = GrowthEventDetections.detect(previous, current, "acme", NOW);
    assertThat(events)
        .filteredOn(event -> GrowthEventCatalog.README_SIGNIFICANTLY_CHANGED.equals(event.type()))
        .extracting(CandidateEvent::eventAt)
        .containsExactly(committed);
    assertThat(events)
        .filteredOn(event -> GrowthEventCatalog.DESCRIPTION_CHANGED.equals(event.type()))
        .extracting(CandidateEvent::eventAt)
        .containsExactly(updated);
  }

  @Test
  void initializedStateDetectsDescriptionAndExternalPr() {
    GrowthEventState previous =
        new GrowthEventState(
            true,
            "readme",
            "sha",
            "old",
            List.of("java"),
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of("acme"),
            5,
            0,
            1,
            true,
            true,
            List.of(),
            List.of(),
            List.of(),
            Boolean.FALSE,
            null);
    Instant opened = Instant.parse("2026-08-30T10:00:00Z");
    Instant merged = Instant.parse("2026-08-30T11:00:00Z");
    GitHubActivitySnapshot current =
        snapshot(
            repo("new", List.of("java"), null, 5, 0),
            "readme",
            List.of(),
            List.of(
                new ActivityPull(
                    77L,
                    "Help",
                    "https://github.com/acme/demo/pull/3",
                    opened,
                    merged,
                    new ActivityActor("alice", "User"),
                    true)),
            List.of(),
            List.of(new ActivityContributor("alice", "User")));
    List<CandidateEvent> events = GrowthEventDetections.detect(previous, current, "acme", NOW);
    assertThat(events)
        .extracting(CandidateEvent::type)
        .containsExactlyInAnyOrder(
            GrowthEventCatalog.DESCRIPTION_CHANGED,
            GrowthEventCatalog.EXTERNAL_PR_OPENED,
            GrowthEventCatalog.EXTERNAL_PR_MERGED);
  }

  @Test
  void goodFirstIssueIsDetectedForNewLabelOnKnownIssue() {
    GrowthEventState previous =
        new GrowthEventState(
            true,
            "readme",
            "sha",
            "demo",
            List.of(),
            null,
            List.of(),
            List.of(9L),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            1,
            0,
            1,
            true,
            true,
            List.of(),
            List.of(),
            List.of(),
            Boolean.FALSE,
            null);
    ActivityIssue issue =
        new ActivityIssue(
            9L,
            "Starter",
            "open",
            "https://github.com/acme/demo/issues/1",
            Instant.parse("2026-08-01T00:00:00Z"),
            new ActivityActor("acme", "User"),
            false,
            true);
    List<CandidateEvent> events =
        GrowthEventDetections.detect(
            previous,
            snapshot(
                repo("demo", List.of(), null, 1, 0),
                "readme",
                List.of(issue),
                List.of(),
                List.of(),
                List.of()),
            "acme",
            NOW);
    assertThat(events)
        .extracting(CandidateEvent::type)
        .contains(GrowthEventCatalog.GOOD_FIRST_ISSUE_PUBLISHED);
  }

  @Test
  void starMilestoneFiresOnlyAfterInitialization() {
    GrowthEventState previous =
        new GrowthEventState(
            true,
            "readme",
            "sha",
            "demo",
            List.of(),
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            9,
            0,
            1,
            true,
            true,
            List.of(),
            List.of(),
            List.of(),
            Boolean.FALSE,
            null);
    List<CandidateEvent> events =
        GrowthEventDetections.detect(
            previous,
            snapshot(
                repo("demo", List.of(), null, 10, 0),
                "readme",
                List.of(),
                List.of(),
                List.of(),
                List.of()),
            "acme",
            NOW);
    assertThat(events).extracting(CandidateEvent::type).contains(GrowthEventCatalog.STAR_MILESTONE);
    assertThat(events).extracting(CandidateEvent::externalId).contains("star:10");
  }

  @Test
  void newReleaseIsDetectedOnce() {
    GrowthEventState previous = initialized();
    ActivityRelease release =
        new ActivityRelease(
            5L,
            false,
            "v1.0.0",
            "1.0.0",
            "https://github.com/acme/demo/releases/tag/v1.0.0",
            Instant.parse("2026-08-20T00:00:00Z"),
            Instant.parse("2026-08-20T00:00:00Z"));
    List<CandidateEvent> first =
        GrowthEventDetections.detect(
            previous,
            snapshot(
                repo("demo", List.of(), null, 1, 0),
                "readme",
                List.of(),
                List.of(),
                List.of(release),
                List.of()),
            "acme",
            NOW);
    GrowthEventState next =
        GrowthEventDetections.snapshot(
            previous,
            snapshot(
                repo("demo", List.of(), null, 1, 0),
                "readme",
                List.of(),
                List.of(),
                List.of(release),
                List.of()),
            "acme");
    List<CandidateEvent> second =
        GrowthEventDetections.detect(
            next,
            snapshot(
                repo("demo", List.of(), null, 1, 0),
                "readme",
                List.of(),
                List.of(),
                List.of(release),
                List.of()),
            "acme",
            NOW);
    assertThat(first)
        .extracting(CandidateEvent::type)
        .contains(GrowthEventCatalog.RELEASE_PUBLISHED);
    assertThat(second)
        .extracting(CandidateEvent::type)
        .doesNotContain(GrowthEventCatalog.RELEASE_PUBLISHED);
  }

  @Test
  void releaseWithoutTimestampUsesCollectedAtFallback() {
    GrowthEventState previous = initialized();
    ActivityRelease release =
        new ActivityRelease(
            9L,
            false,
            "v9.0.0",
            "9.0.0",
            "https://github.com/acme/demo/releases/tag/v9.0.0",
            null,
            null);
    Instant collectedAt = Instant.parse("2026-09-01T08:15:00Z");
    List<CandidateEvent> events =
        GrowthEventDetections.detect(
            previous,
            snapshot(
                repo("demo", List.of(), null, 1, 0),
                "readme",
                List.of(),
                List.of(),
                List.of(release),
                List.of()),
            "acme",
            collectedAt);
    assertThat(events)
        .filteredOn(event -> GrowthEventCatalog.RELEASE_PUBLISHED.equals(event.type()))
        .singleElement()
        .extracting(CandidateEvent::eventAt)
        .isEqualTo(collectedAt);
  }

  @Test
  void socialPreviewIsRememberedBeforeItIsCompared() {
    GrowthEventState previous = initialized();
    GitHubActivitySnapshot current = previewSnapshot(null, null);
    assertThat(GrowthEventDetections.detect(previous, current, "acme", NOW))
        .extracting(CandidateEvent::type)
        .doesNotContain(GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED);
    GrowthEventState stored =
        GrowthEventDetections.snapshot(
            previous, previewSnapshot(true, "https://img/a.png"), "acme");
    assertThat(stored.customSocialPreview()).isTrue();
    assertThat(
            GrowthEventDetections.detect(
                stored, previewSnapshot(true, "https://img/a.png"), "acme", NOW))
        .extracting(CandidateEvent::type)
        .doesNotContain(GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED);
  }

  @Test
  void socialPreviewSetChangeAndRemoval() {
    GrowthEventState none = withPreview(false, null);
    CandidateEvent set =
        GrowthEventDetections.detect(none, previewSnapshot(true, "https://img/a.png"), "acme", NOW)
            .stream()
            .filter(event -> GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED.equals(event.type()))
            .findFirst()
            .orElseThrow();
    assertThat(set.title()).isEqualTo("Social preview set");

    GrowthEventState custom = withPreview(true, "https://img/a.png");
    CandidateEvent changed =
        GrowthEventDetections.detect(
                custom, previewSnapshot(true, "https://img/b.png"), "acme", NOW)
            .stream()
            .filter(event -> GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED.equals(event.type()))
            .findFirst()
            .orElseThrow();
    assertThat(changed.title()).isEqualTo("Social preview changed");

    CandidateEvent removed =
        GrowthEventDetections.detect(
                custom, previewSnapshot(false, "https://generated"), "acme", NOW)
            .stream()
            .filter(event -> GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED.equals(event.type()))
            .findFirst()
            .orElseThrow();
    assertThat(removed.title()).isEqualTo("Social preview removed");

    assertThat(
            GrowthEventDetections.detect(
                none, previewSnapshot(false, "https://generated"), "acme", NOW))
        .extracting(CandidateEvent::type)
        .doesNotContain(GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED);
    assertThat(
            GrowthEventCatalog.automaticDefaults().get(GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED))
        .isTrue();
  }

  @Test
  void topicsHomepageExternalIssueAndMilestonesAreDetected() {
    GrowthEventState previous =
        new GrowthEventState(
            true,
            "readme",
            "sha",
            "demo",
            List.of("java"),
            "https://old.example",
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of("acme"),
            9,
            0,
            1,
            true,
            false,
            List.of(),
            List.of(),
            List.of(),
            Boolean.FALSE,
            null);
    Instant opened = Instant.parse("2026-08-29T09:00:00Z");
    ActivityIssue externalIssue =
        new ActivityIssue(
            44L,
            "Help",
            "open",
            "https://github.com/acme/demo/issues/44",
            opened,
            new ActivityActor("alice", "User"),
            false,
            false);
    ActivityIssue pullAsIssue =
        new ActivityIssue(
            45L,
            "PR",
            "open",
            "https://github.com/acme/demo/issues/45",
            opened,
            new ActivityActor("alice", "User"),
            true,
            false);
    ActivityIssue gfiWithoutCreatedAt =
        new ActivityIssue(
            46L,
            "Starter",
            "open",
            "https://github.com/acme/demo/issues/46",
            null,
            new ActivityActor("acme", "User"),
            false,
            true);
    List<CandidateEvent> events =
        GrowthEventDetections.detect(
            previous,
            snapshot(
                repo("demo", List.of("rust"), "https://new.example", 10, 10),
                "readme",
                List.of(externalIssue, pullAsIssue, gfiWithoutCreatedAt),
                List.of(
                    new ActivityPull(
                        88L,
                        "Owner PR",
                        "https://github.com/acme/demo/pull/88",
                        null,
                        null,
                        new ActivityActor("acme", "User"),
                        false),
                    new ActivityPull(
                        89L,
                        "External",
                        "https://github.com/acme/demo/pull/89",
                        null,
                        Instant.parse("2026-08-29T10:00:00Z"),
                        new ActivityActor("bob", "User"),
                        true)),
                List.of(),
                List.of(
                    new ActivityContributor("alice", "User"),
                    new ActivityContributor("  ", "User"),
                    new ActivityContributor(null, "User"))),
            "acme",
            NOW);
    assertThat(events)
        .extracting(CandidateEvent::type)
        .contains(
            GrowthEventCatalog.TOPICS_CHANGED,
            GrowthEventCatalog.HOMEPAGE_CHANGED,
            GrowthEventCatalog.EXTERNAL_ISSUE_OPENED,
            GrowthEventCatalog.GOOD_FIRST_ISSUE_PUBLISHED,
            GrowthEventCatalog.EXTERNAL_PR_OPENED,
            GrowthEventCatalog.EXTERNAL_PR_MERGED,
            GrowthEventCatalog.FIRST_EXTERNAL_FORK,
            GrowthEventCatalog.STAR_MILESTONE,
            GrowthEventCatalog.FORK_MILESTONE);

    GrowthEventState next =
        GrowthEventDetections.snapshot(
            previous,
            snapshot(
                repo("demo", List.of("rust"), "https://new.example", 10, 10),
                "readme",
                List.of(externalIssue, pullAsIssue, gfiWithoutCreatedAt),
                List.of(),
                List.of(),
                List.of(
                    new ActivityContributor("alice", "User"),
                    new ActivityContributor("  ", "User"))),
            "acme");
    assertThat(next.gfiIssueIdsOrEmpty()).contains(46L);
    assertThat(next.issueIdsOrEmpty()).contains(44L, 46L).doesNotContain(45L);
    assertThat(next.contributorLoginsOrEmpty()).containsExactly("acme", "alice");
    assertThat(next.firstExternalForkRecorded()).isTrue();
  }

  @Test
  void contributorMilestoneFiresWhenThresholdCrossed() {
    GrowthEventState previous =
        new GrowthEventState(
            true,
            "readme",
            "sha",
            "demo",
            List.of(),
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            1,
            0,
            9,
            true,
            true,
            List.of(),
            List.of(),
            List.of(),
            Boolean.FALSE,
            null);
    List<ActivityContributor> contributors = new java.util.ArrayList<>();
    for (int i = 0; i < 10; i++) {
      contributors.add(new ActivityContributor("u" + i, "User"));
    }
    List<CandidateEvent> events =
        GrowthEventDetections.detect(
            previous,
            snapshot(
                repo("demo", List.of(), null, 1, 0),
                "readme",
                List.of(),
                List.of(),
                List.of(),
                contributors),
            "acme",
            NOW);
    assertThat(events)
        .extracting(CandidateEvent::type)
        .contains(GrowthEventCatalog.CONTRIBUTOR_MILESTONE);
  }

  @Test
  void oldStateJsonWithoutSocialPreviewDoesNotInventAValue() throws Exception {
    String json =
        """
        {"initialized":true,"readmeText":"readme","readmeSha":"sha","description":"demo","topics":[],
        "stars":1,"forks":0,"contributors":1,"firstExternalContributorRecorded":true,"firstExternalForkRecorded":true}
        """;
    GrowthEventState state =
        tools.jackson.databind.json.JsonMapper.builder()
            .build()
            .readValue(json, GrowthEventState.class);
    assertThat(state.customSocialPreview()).isNull();
    assertThat(
            GrowthEventDetections.detect(
                state, previewSnapshot(true, "https://img/a.png"), "acme", NOW))
        .extracting(CandidateEvent::type)
        .doesNotContain(GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED);
    assertThat(
            GrowthEventDetections.snapshot(
                    state, previewSnapshot(true, "https://img/a.png"), "acme")
                .customSocialPreview())
        .isTrue();
  }

  private static GitHubActivitySnapshot previewSnapshot(Boolean custom, String url) {
    return new GitHubActivitySnapshot(
        repo("demo", List.of(), null, 1, 0),
        "readme",
        "sha",
        null,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        custom,
        url);
  }

  private static GrowthEventState withPreview(boolean custom, String url) {
    GrowthEventState base = initialized();
    return new GrowthEventState(
        base.initialized(),
        base.readmeText(),
        base.readmeSha(),
        base.description(),
        base.topics(),
        base.homepage(),
        base.gfiIssueIds(),
        base.issueIds(),
        base.openedPrIds(),
        base.mergedPrIds(),
        base.releaseIds(),
        base.contributorLogins(),
        base.stars(),
        base.forks(),
        base.contributors(),
        base.firstExternalContributorRecorded(),
        base.firstExternalForkRecorded(),
        base.firedStarMilestones(),
        base.firedForkMilestones(),
        base.firedContributorMilestones(),
        custom,
        url);
  }

  private static GrowthEventState initialized() {
    return new GrowthEventState(
        true,
        "readme",
        "sha",
        "demo",
        List.of(),
        null,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        1,
        0,
        1,
        true,
        true,
        List.of(),
        List.of(),
        List.of(),
        Boolean.FALSE,
        null);
  }

  private static GitHubActivitySnapshot snapshot(
      ActivityRepository repository,
      String readme,
      List<ActivityIssue> issues,
      List<ActivityPull> pulls,
      List<ActivityRelease> releases,
      List<ActivityContributor> contributors) {
    return snapshot(repository, readme, "sha", null, issues, pulls, releases, contributors);
  }

  private static GitHubActivitySnapshot snapshot(
      ActivityRepository repository,
      String readme,
      String readmeSha,
      Instant readmeCommittedAt,
      List<ActivityIssue> issues,
      List<ActivityPull> pulls,
      List<ActivityRelease> releases,
      List<ActivityContributor> contributors) {
    return new GitHubActivitySnapshot(
        repository,
        readme,
        readmeSha,
        readmeCommittedAt,
        issues,
        pulls,
        releases,
        contributors,
        Boolean.FALSE,
        null);
  }

  private static ActivityRepository repo(
      String description, List<String> topics, String homepage, int stars, int forks) {
    return new ActivityRepository(
        description,
        "https://github.com/acme/demo",
        Instant.parse("2026-01-01T00:00:00Z"),
        topics,
        homepage,
        stars,
        forks);
  }
}
