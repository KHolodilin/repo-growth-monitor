package com.kholodilin.repogrowth.events.util;

import com.kholodilin.repogrowth.events.model.ActivityIssue;
import com.kholodilin.repogrowth.events.model.ActivityPull;
import com.kholodilin.repogrowth.events.model.CandidateEvent;
import com.kholodilin.repogrowth.events.model.ExternalActor;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import com.kholodilin.repogrowth.events.model.GrowthEventCatalog;
import com.kholodilin.repogrowth.events.model.GrowthEventState;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Community-category growth event detections. */
public final class GrowthEventCommunityDetections {

  private GrowthEventCommunityDetections() {}

  public static List<CandidateEvent> detect(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      String ownerLogin,
      Instant collectedAt) {
    List<CandidateEvent> events = new ArrayList<>();
    events.addAll(issueEvents(previous, current, ownerLogin, collectedAt));
    events.addAll(pullEvents(previous, current, ownerLogin, collectedAt));
    return events;
  }

  private static List<CandidateEvent> issueEvents(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      String ownerLogin,
      Instant collectedAt) {
    List<CandidateEvent> events = new ArrayList<>();
    Set<Long> knownIssues = new HashSet<>(previous.issueIdsOrEmpty());
    Set<Long> knownGfi = new HashSet<>(previous.gfiIssueIdsOrEmpty());
    for (ActivityIssue issue : current.issuesOrEmpty()) {
      if (issue.pullRequestIssue()) {
        continue;
      }
      boolean newIssue = !knownIssues.contains(issue.id());
      boolean newGfi = issue.hasGoodFirstIssueLabel() && !knownGfi.contains(issue.id());
      Instant at = issue.createdAt() != null ? issue.createdAt() : collectedAt;
      if (newGfi && ("open".equalsIgnoreCase(issue.state()) || newIssue)) {
        events.add(
            new CandidateEvent(
                at,
                GrowthEventCatalog.CATEGORY_COMMUNITY,
                GrowthEventCatalog.GOOD_FIRST_ISSUE_PUBLISHED,
                "Good first issue published",
                issue.title(),
                issue.htmlUrl(),
                GrowthEventCatalog.SOURCE_GITHUB,
                "gfi:" + issue.id()));
      }
      if (newIssue && isExternalIssue(issue, ownerLogin)) {
        events.add(
            new CandidateEvent(
                at,
                GrowthEventCatalog.CATEGORY_COMMUNITY,
                GrowthEventCatalog.EXTERNAL_ISSUE_OPENED,
                "External issue opened",
                issue.title(),
                issue.htmlUrl(),
                GrowthEventCatalog.SOURCE_GITHUB,
                "issue:" + issue.id()));
      }
    }
    return events;
  }

  private static boolean isExternalIssue(ActivityIssue issue, String ownerLogin) {
    return issue.user() != null
        && ExternalActor.isExternal(issue.user().login(), issue.user().type(), ownerLogin);
  }

  private static List<CandidateEvent> pullEvents(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      String ownerLogin,
      Instant collectedAt) {
    List<CandidateEvent> events = new ArrayList<>();
    Set<Long> knownOpened = new HashSet<>(previous.openedPrIdsOrEmpty());
    Set<Long> knownMerged = new HashSet<>(previous.mergedPrIdsOrEmpty());
    for (ActivityPull pull : current.pullsOrEmpty()) {
      if (!isExternalPull(pull, ownerLogin)) {
        continue;
      }
      addOpened(events, pull, knownOpened, collectedAt);
      addMerged(events, pull, knownMerged, collectedAt);
    }
    return events;
  }

  private static boolean isExternalPull(ActivityPull pull, String ownerLogin) {
    return pull.user() != null
        && ExternalActor.isExternal(pull.user().login(), pull.user().type(), ownerLogin);
  }

  private static void addOpened(
      List<CandidateEvent> events, ActivityPull pull, Set<Long> knownOpened, Instant collectedAt) {
    if (knownOpened.contains(pull.id())) {
      return;
    }
    events.add(
        new CandidateEvent(
            pull.createdAt() != null ? pull.createdAt() : collectedAt,
            GrowthEventCatalog.CATEGORY_COMMUNITY,
            GrowthEventCatalog.EXTERNAL_PR_OPENED,
            "External pull request opened",
            pull.title(),
            pull.htmlUrl(),
            GrowthEventCatalog.SOURCE_GITHUB,
            "pr-open:" + pull.id()));
  }

  private static void addMerged(
      List<CandidateEvent> events, ActivityPull pull, Set<Long> knownMerged, Instant collectedAt) {
    if (!pull.mergedPull() || knownMerged.contains(pull.id())) {
      return;
    }
    events.add(
        new CandidateEvent(
            pull.mergedAt() != null ? pull.mergedAt() : collectedAt,
            GrowthEventCatalog.CATEGORY_COMMUNITY,
            GrowthEventCatalog.EXTERNAL_PR_MERGED,
            "External pull request merged",
            pull.title(),
            pull.htmlUrl(),
            GrowthEventCatalog.SOURCE_GITHUB,
            "pr-merged:" + pull.id()));
  }
}
