package com.kholodilin.repogrowth.events.service;

import com.kholodilin.repogrowth.events.model.ActivityRepository;
import com.kholodilin.repogrowth.events.model.CandidateEvent;
import com.kholodilin.repogrowth.events.model.ExternalActor;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import com.kholodilin.repogrowth.events.model.GrowthEventCatalog;
import com.kholodilin.repogrowth.events.model.GrowthEventState;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** First-time and numeric milestone growth event detections. */
final class GrowthEventMilestoneDetections {

  private GrowthEventMilestoneDetections() {}

  static List<CandidateEvent> detect(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      String ownerLogin,
      Instant collectedAt) {
    List<CandidateEvent> events = new ArrayList<>();
    ActivityRepository repository = current.repository();
    addFirsts(events, previous, current, ownerLogin, collectedAt, repository.htmlUrl());
    if (previous.initialized()) {
      addThresholds(events, previous, current, collectedAt, repository.htmlUrl());
    }
    return events;
  }

  private static void addFirsts(
      List<CandidateEvent> events,
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      String ownerLogin,
      Instant collectedAt,
      String repositoryUrl) {
    if (!previous.firstExternalContributorRecorded()
        && hasExternalContributor(current, ownerLogin)) {
      events.add(
          new CandidateEvent(
              collectedAt,
              GrowthEventCatalog.CATEGORY_COMMUNITY,
              GrowthEventCatalog.FIRST_EXTERNAL_CONTRIBUTOR,
              "First external contributor",
              null,
              repositoryUrl,
              GrowthEventCatalog.SOURCE_SYSTEM,
              "first-external-contributor"));
    }
    if (!previous.firstExternalForkRecorded()
        && current.repository().forksCount() > 0
        && previous.initialized()) {
      events.add(
          new CandidateEvent(
              collectedAt,
              GrowthEventCatalog.CATEGORY_MILESTONE,
              GrowthEventCatalog.FIRST_EXTERNAL_FORK,
              "First fork",
              null,
              repositoryUrl,
              GrowthEventCatalog.SOURCE_SYSTEM,
              "first-external-fork"));
    }
  }

  private static void addThresholds(
      List<CandidateEvent> events,
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      Instant collectedAt,
      String repositoryUrl) {
    ActivityRepository repository = current.repository();
    for (int threshold :
        newlyCrossed(
            previous.firedStarMilestonesOrEmpty(),
            previous.stars(),
            repository.stargazersCount(),
            GrowthEventCatalog.STAR_THRESHOLDS)) {
      events.add(
          milestone(
              collectedAt,
              GrowthEventCatalog.STAR_MILESTONE,
              threshold + " stars",
              "star:" + threshold,
              repositoryUrl));
    }
    for (int threshold :
        newlyCrossed(
            previous.firedForkMilestonesOrEmpty(),
            previous.forks(),
            repository.forksCount(),
            GrowthEventCatalog.FORK_THRESHOLDS)) {
      events.add(
          milestone(
              collectedAt,
              GrowthEventCatalog.FORK_MILESTONE,
              threshold + " forks",
              "fork:" + threshold,
              repositoryUrl));
    }
    int contributorCount = current.contributorsOrEmpty().size();
    for (int threshold :
        newlyCrossed(
            previous.firedContributorMilestonesOrEmpty(),
            previous.contributors(),
            contributorCount,
            GrowthEventCatalog.CONTRIBUTOR_THRESHOLDS)) {
      events.add(
          milestone(
              collectedAt,
              GrowthEventCatalog.CONTRIBUTOR_MILESTONE,
              threshold + " contributors",
              "contributors:" + threshold,
              repositoryUrl));
    }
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
}
