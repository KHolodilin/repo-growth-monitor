package com.kholodilin.repogrowth.events.service;

import com.kholodilin.repogrowth.events.model.ActivityContributor;
import com.kholodilin.repogrowth.events.model.ActivityIssue;
import com.kholodilin.repogrowth.events.model.ActivityPull;
import com.kholodilin.repogrowth.events.model.ActivityRelease;
import com.kholodilin.repogrowth.events.model.ActivityRepository;
import com.kholodilin.repogrowth.events.model.CandidateEvent;
import com.kholodilin.repogrowth.events.model.ExternalActor;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import com.kholodilin.repogrowth.events.model.GrowthEventCatalog;
import com.kholodilin.repogrowth.events.model.GrowthEventState;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class GrowthEventDetections {

  private GrowthEventDetections() {}

  public static List<CandidateEvent> detect(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      String ownerLogin,
      Instant collectedAt) {
    List<CandidateEvent> events = new ArrayList<>();
    if (previous.initialized()) {
      events.addAll(discoverability(previous, current, collectedAt));
      events.addAll(community(previous, current, ownerLogin, collectedAt));
      events.addAll(releases(previous, current));
    }
    events.addAll(milestones(previous, current, ownerLogin, collectedAt));
    return events;
  }

  public static GrowthEventState snapshot(
      GrowthEventState previous, GitHubActivitySnapshot current, String ownerLogin) {
    ActivityRepository repository = current.repository();
    List<Long> gfiIds =
        current.issuesOrEmpty().stream()
            .filter(issue -> !issue.pullRequestIssue() && issue.hasGoodFirstIssueLabel())
            .map(ActivityIssue::id)
            .toList();
    List<Long> issueIds =
        current.issuesOrEmpty().stream()
            .filter(issue -> !issue.pullRequestIssue())
            .map(ActivityIssue::id)
            .toList();
    List<Long> openedPrIds = current.pullsOrEmpty().stream().map(ActivityPull::id).toList();
    List<Long> mergedPrIds =
        current.pullsOrEmpty().stream()
            .filter(ActivityPull::mergedPull)
            .map(ActivityPull::id)
            .toList();
    List<Long> releaseIds =
        current.releasesOrEmpty().stream()
            .filter(release -> !Boolean.TRUE.equals(release.draft()))
            .map(ActivityRelease::id)
            .toList();
    List<String> contributorLogins =
        current.contributorsOrEmpty().stream()
            .map(ActivityContributor::login)
            .filter(login -> login != null && !login.isBlank())
            .toList();
    boolean firstContributor =
        previous.firstExternalContributorRecorded() || hasExternalContributor(current, ownerLogin);
    boolean firstFork = previous.firstExternalForkRecorded() || repository.forksCount() > 0;
    return new GrowthEventState(
        true,
        current.readmeText(),
        current.readmeSha(),
        repository.description(),
        repository.topicsOrEmpty(),
        blankToNull(repository.homepage()),
        mergeIds(previous.gfiIssueIdsOrEmpty(), gfiIds),
        mergeIds(previous.issueIdsOrEmpty(), issueIds),
        mergeIds(previous.openedPrIdsOrEmpty(), openedPrIds),
        mergeIds(previous.mergedPrIdsOrEmpty(), mergedPrIds),
        mergeIds(previous.releaseIdsOrEmpty(), releaseIds),
        mergeLogins(previous.contributorLoginsOrEmpty(), contributorLogins),
        repository.stargazersCount(),
        repository.forksCount(),
        contributorLogins.size(),
        firstContributor,
        firstFork,
        crossed(
            previous.firedStarMilestonesOrEmpty(),
            previous.stars(),
            repository.stargazersCount(),
            GrowthEventCatalog.STAR_THRESHOLDS,
            previous.initialized()),
        crossed(
            previous.firedForkMilestonesOrEmpty(),
            previous.forks(),
            repository.forksCount(),
            GrowthEventCatalog.FORK_THRESHOLDS,
            previous.initialized()),
        crossed(
            previous.firedContributorMilestonesOrEmpty(),
            previous.contributors(),
            contributorLogins.size(),
            GrowthEventCatalog.CONTRIBUTOR_THRESHOLDS,
            previous.initialized()),
        current.customSocialPreview() != null
            ? current.customSocialPreview()
            : previous.customSocialPreview(),
        current.customSocialPreview() == null
            ? previous.socialPreviewUrl()
            : Boolean.TRUE.equals(current.customSocialPreview())
                ? blankToNull(current.socialPreviewUrl())
                : null);
  }

  static List<CandidateEvent> discoverability(
      GrowthEventState previous, GitHubActivitySnapshot current, Instant collectedAt) {
    List<CandidateEvent> events = new ArrayList<>();
    Instant readmeAt = occurredAt(current.readmeCommittedAt(), collectedAt);
    Instant metadataAt = occurredAt(current.repository().updatedAt(), collectedAt);
    if (ReadmeSignificance.significant(previous.readmeText(), current.readmeText())) {
      events.add(
          new CandidateEvent(
              readmeAt,
              GrowthEventCatalog.CATEGORY_DISCOVERABILITY,
              GrowthEventCatalog.README_SIGNIFICANTLY_CHANGED,
              "README significantly changed",
              null,
              null,
              GrowthEventCatalog.SOURCE_GITHUB,
              "readme:"
                  + Objects.requireNonNullElse(
                      current.readmeSha(),
                      Integer.toHexString(
                          ReadmeSignificance.normalize(current.readmeText()).hashCode()))));
    }
    ActivityRepository repository = current.repository();
    if (!Objects.equals(normalize(previous.description()), normalize(repository.description()))) {
      events.add(
          new CandidateEvent(
              metadataAt,
              GrowthEventCatalog.CATEGORY_DISCOVERABILITY,
              GrowthEventCatalog.DESCRIPTION_CHANGED,
              "Repository description changed",
              repository.description(),
              repository.htmlUrl(),
              GrowthEventCatalog.SOURCE_GITHUB,
              "description:" + Objects.requireNonNullElse(repository.description(), "")));
    }
    if (!previous.topicsOrEmpty().equals(repository.topicsOrEmpty())) {
      events.add(
          new CandidateEvent(
              metadataAt,
              GrowthEventCatalog.CATEGORY_DISCOVERABILITY,
              GrowthEventCatalog.TOPICS_CHANGED,
              "Repository topics changed",
              String.join(", ", repository.topicsOrEmpty()),
              repository.htmlUrl(),
              GrowthEventCatalog.SOURCE_GITHUB,
              "topics:" + String.join(",", repository.topicsOrEmpty())));
    }
    if (!Objects.equals(normalize(previous.homepage()), normalize(repository.homepage()))) {
      events.add(
          new CandidateEvent(
              metadataAt,
              GrowthEventCatalog.CATEGORY_DISCOVERABILITY,
              GrowthEventCatalog.HOMEPAGE_CHANGED,
              "Repository homepage changed",
              repository.homepage(),
              repository.htmlUrl(),
              GrowthEventCatalog.SOURCE_GITHUB,
              "homepage:" + Objects.requireNonNullElse(repository.homepage(), "")));
    }
    events.addAll(socialPreview(previous, current, collectedAt, repository.htmlUrl()));
    return events;
  }

  static List<CandidateEvent> socialPreview(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      Instant collectedAt,
      String repositoryUrl) {
    return GrowthEventSocialPreview.detect(previous, current, collectedAt, repositoryUrl);
  }

  static List<CandidateEvent> community(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      String ownerLogin,
      Instant collectedAt) {
    return GrowthEventCommunityDetections.detect(previous, current, ownerLogin, collectedAt);
  }

  static List<CandidateEvent> releases(GrowthEventState previous, GitHubActivitySnapshot current) {
    Set<Long> known = new HashSet<>(previous.releaseIdsOrEmpty());
    List<CandidateEvent> events = new ArrayList<>();
    for (ActivityRelease release : current.releasesOrEmpty()) {
      if (Boolean.TRUE.equals(release.draft()) || known.contains(release.id())) {
        continue;
      }
      events.add(
          new CandidateEvent(
              release.timestamp() != null ? release.timestamp() : Instant.now(),
              GrowthEventCatalog.CATEGORY_RELEASE,
              GrowthEventCatalog.RELEASE_PUBLISHED,
              "Release " + release.displayName(),
              release.tagName(),
              release.htmlUrl(),
              GrowthEventCatalog.SOURCE_GITHUB,
              "release:" + release.id()));
    }
    return events;
  }

  static List<CandidateEvent> milestones(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      String ownerLogin,
      Instant collectedAt) {
    return GrowthEventMilestoneDetections.detect(previous, current, ownerLogin, collectedAt);
  }

  private static CandidateEvent milestone(
      Instant at, String type, String title, String externalId, String url) {
    return new CandidateEvent(
        at,
        GrowthEventCatalog.CATEGORY_MILESTONE,
        type,
        title,
        null,
        url,
        GrowthEventCatalog.SOURCE_SYSTEM,
        externalId);
  }

  private static boolean hasExternalContributor(GitHubActivitySnapshot current, String ownerLogin) {
    return current.contributorsOrEmpty().stream()
        .anyMatch(contributor ->
            ExternalActor.isExternal(contributor.login(), contributor.type(), ownerLogin));
  }

  private static List<Integer> newlyCrossed(
      List<Integer> already, int previous, int current, List<Integer> thresholds) {
    List<Integer> result = new ArrayList<>();
    for (int threshold : thresholds) {
      if (already.contains(threshold)) {
        continue;
      }
      if (previous < threshold && current >= threshold) {
        result.add(threshold);
      }
    }
    return result;
  }

  private static List<Integer> crossed(
      List<Integer> already,
      int previous,
      int current,
      List<Integer> thresholds,
      boolean initialized) {
    Set<Integer> next = new HashSet<>(already);
    if (initialized) {
      next.addAll(newlyCrossed(already, previous, current, thresholds));
    }
    return next.stream().sorted().toList();
  }

  private static List<Long> mergeIds(List<Long> previous, List<Long> current) {
    Set<Long> merged = new HashSet<>(previous);
    merged.addAll(current);
    return merged.stream().sorted().toList();
  }

  private static List<String> mergeLogins(List<String> previous, List<String> current) {
    Set<String> merged = new HashSet<>(previous);
    merged.addAll(current);
    return merged.stream().sorted().toList();
  }

  private static Instant occurredAt(Instant actual, Instant collectedAt) {
    return actual != null ? actual : collectedAt;
  }

  private static String normalize(String value) {
    return value == null ? "" : value.trim();
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
