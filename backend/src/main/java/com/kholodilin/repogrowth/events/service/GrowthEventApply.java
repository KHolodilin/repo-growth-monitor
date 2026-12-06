package com.kholodilin.repogrowth.events.service;

import com.kholodilin.collector.contracts.CollectorProtocol.ContributorObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.IssueObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.PullObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ReleaseObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.events.model.ActivityActor;
import com.kholodilin.repogrowth.events.model.ActivityContributor;
import com.kholodilin.repogrowth.events.model.ActivityIssue;
import com.kholodilin.repogrowth.events.model.ActivityPull;
import com.kholodilin.repogrowth.events.model.ActivityRelease;
import com.kholodilin.repogrowth.events.model.ActivityRepository;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import com.kholodilin.repogrowth.events.model.GrowthEventCatalog;
import com.kholodilin.repogrowth.events.model.GrowthEventSetting;
import com.kholodilin.repogrowth.events.repository.GrowthEventJdbcRepository;
import com.kholodilin.repogrowth.events.repository.GrowthEventSettingJdbcRepository;
import com.kholodilin.repogrowth.events.repository.GrowthEventStateJdbcRepository;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Events-owned persistence for GROWTH_EVENTS collector snapshots. */
@Service
public class GrowthEventApply {
  private final GrowthEventStateJdbcRepository eventState;
  private final GrowthEventJdbcRepository events;
  private final GrowthEventSettingJdbcRepository settings;
  private final JsonMapper json;

  public GrowthEventApply(
      GrowthEventStateJdbcRepository eventState,
      GrowthEventJdbcRepository events,
      GrowthEventSettingJdbcRepository settings,
      JsonMapper json) {
    this.eventState = eventState;
    this.events = events;
    this.settings = settings;
    this.json = json;
  }

  /** Ensure default automatic growth-event toggles exist for collection configuration. */
  public List<GrowthEventSetting> ensureDefaults(long repositoryId) {
    return settings.ensureDefaults(repositoryId);
  }

  @Transactional
  public void apply(long id, String configurationSnapshot, String ownerLogin, Snapshot snapshot) {
    var observation = activitySnapshot(snapshot);
    var previous = eventState.find(id);
    JsonNode settings = json.readTree(configurationSnapshot).path("growthEventSettings");
    for (var candidate :
        GrowthEventDetections.detect(previous, observation, ownerLogin, snapshot.observedAt()))
      if (settings.path(candidate.type()).asBoolean(false)) events.insertIgnore(id, candidate);
    if (observation.readmeCommittedAt() != null)
      events.pullEventAtBack(
          id, GrowthEventCatalog.README_SIGNIFICANTLY_CHANGED, observation.readmeCommittedAt());
    if (observation.repository().updatedAt() != null)
      for (String type :
          List.of(
              GrowthEventCatalog.DESCRIPTION_CHANGED,
              GrowthEventCatalog.TOPICS_CHANGED,
              GrowthEventCatalog.HOMEPAGE_CHANGED))
        events.pullEventAtBack(id, type, observation.repository().updatedAt());
    eventState.upsert(id, GrowthEventDetections.snapshot(previous, observation, ownerLogin));
  }

  private GitHubActivitySnapshot activitySnapshot(Snapshot snapshot) {
    RepositoryObservation remote = Objects.requireNonNull(snapshot.repository(), "repository");
    var readme = snapshot.readme();
    var preview = snapshot.socialPreview();
    return new GitHubActivitySnapshot(
        toRepository(remote),
        readme == null ? null : readme.text(),
        readme == null ? null : readme.sha(),
        snapshot.readmeCommittedAt(),
        snapshot.issues().stream().map(this::toIssue).toList(),
        snapshot.pulls().stream().map(this::toPull).toList(),
        snapshot.releases().stream().map(this::toRelease).toList(),
        snapshot.contributors().stream().map(this::toContributor).toList(),
        preview == null ? null : preview.usesCustomOpenGraphImage(),
        preview == null ? null : preview.openGraphImageUrl());
  }

  private static ActivityRepository toRepository(RepositoryObservation remote) {
    return new ActivityRepository(
        remote.description(),
        remote.htmlUrl(),
        remote.updatedAt(),
        remote.topicsOrEmpty(),
        remote.homepage(),
        Math.toIntExact(remote.stars()),
        Math.toIntExact(remote.forks()));
  }

  private ActivityIssue toIssue(IssueObservation issue) {
    return new ActivityIssue(
        issue.id(),
        issue.title(),
        issue.state(),
        issue.htmlUrl(),
        issue.createdAt(),
        actor(issue.actorLogin(), issue.actorType()),
        issue.pullRequest(),
        issue.goodFirstIssue());
  }

  private ActivityPull toPull(PullObservation pull) {
    return new ActivityPull(
        pull.id(),
        pull.title(),
        pull.htmlUrl(),
        pull.createdAt(),
        pull.mergedAt(),
        actor(pull.actorLogin(), pull.actorType()),
        pull.merged());
  }

  private ActivityRelease toRelease(ReleaseObservation release) {
    return new ActivityRelease(
        release.id(),
        release.draft(),
        release.tagName(),
        release.name(),
        release.htmlUrl(),
        release.publishedAt(),
        release.createdAt());
  }

  private ActivityContributor toContributor(ContributorObservation contributor) {
    return new ActivityContributor(contributor.login(), contributor.type());
  }

  private static ActivityActor actor(String login, String type) {
    return login == null ? null : new ActivityActor(login, type);
  }
}
