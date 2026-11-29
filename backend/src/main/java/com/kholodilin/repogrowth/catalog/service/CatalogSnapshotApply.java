package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.collector.contracts.CollectorProtocol.CommunityFilesObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.ReadmeObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ReleaseObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.SocialPreviewObservation;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositoryHealthFacts;
import com.kholodilin.repogrowth.catalog.repository.GitHubOwnerJdbcRepository;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Catalog-owned persistence for collector discovery and stats snapshots. */
@Service
public class CatalogSnapshotApply {
  private final RepositoryJdbcRepository repositories;
  private final GitHubOwnerJdbcRepository owners;

  public CatalogSnapshotApply(
      RepositoryJdbcRepository repositories, GitHubOwnerJdbcRepository owners) {
    this.repositories = repositories;
    this.owners = owners;
  }

  /** Result of discovering one remote repository; collection orchestrates publication next. */
  public record DiscoveredApplyResult(long repositoryId, RepositoryObservation remote) {}

  /** Result of applying stats; collection orchestrates publication and topic sync next. */
  public record StatsApplyResult(
      long repositoryId, RepositoryObservation remote, List<String> topics) {}

  public Optional<Repository> findById(long id) {
    return repositories.findById(id);
  }

  public Optional<Repository> findByGithubId(long githubId) {
    return repositories.findByGithubId(githubId);
  }

  public List<Repository> findTracked() {
    return repositories.findTracked();
  }

  public List<String> topics(long repositoryId) {
    return repositories.findTopics(repositoryId);
  }

  public void setTrafficPermissionMissing(long repositoryId, boolean missing) {
    repositories.setTrafficPermissionMissing(repositoryId, missing);
  }

  @Transactional
  public DiscoveredApplyResult upsertDiscovered(RepositoryObservation remote, Instant observedAt) {
    if (remote.owner() == null
        || remote.owner().login() == null
        || remote.owner().login().isBlank())
      throw new IllegalArgumentException("Discovery owner identity missing");
    OwnerType ownerType =
        "Organization".equalsIgnoreCase(remote.owner().type())
            ? OwnerType.ORGANIZATION
            : OwnerType.USER;
    long owner =
        owners
            .upsert(
                Long.parseLong(remote.owner().githubId()),
                remote.owner().login(),
                ownerType,
                remote.owner().avatarUrl(),
                remote.owner().htmlUrl())
            .id();
    var existing = repositories.findByGithubId(remote.githubIdAsLong());
    String visibility = existing.map(Repository::visibility).orElse(remote.resolvedVisibility());
    Integer watchers;
    if (remote.watchers() == null) {
      // Keep prior measured value; Optional.map drops null watchers so do not use map+orElse.
      watchers = existing.isPresent() ? existing.get().watchers() : null;
    } else {
      watchers = Math.toIntExact(remote.watchers());
    }
    int contributors = existing.map(Repository::contributors).orElse(0);
    var stored =
        repositories.upsertKeepingTracking(
            new Repository(
                null,
                remote.githubIdAsLong(),
                owner,
                remote.name(),
                remote.fullName(),
                remote.description(),
                visibility,
                remote.defaultBranch(),
                remote.language(),
                remote.fork(),
                remote.archived(),
                Math.toIntExact(remote.stars()),
                watchers,
                Math.toIntExact(remote.forks()),
                Math.toIntExact(remote.openIssues()),
                contributors,
                false,
                remote.createdAt(),
                remote.updatedAt(),
                remote.pushedAt(),
                null,
                null,
                null,
                null,
                null));
    repositories.markAccountAccessible(stored.id());
    repositories.replaceTopics(stored.id(), remote.topicsOrEmpty());
    return new DiscoveredApplyResult(stored.id(), remote);
  }

  @Transactional
  public StatsApplyResult applyStats(long id, Snapshot snapshot) {
    var current = repositories.findById(id).orElseThrow();
    var remote = Objects.requireNonNull(snapshot.repository(), "repository");
    if (remote.githubIdAsLong() != current.githubId())
      throw new IllegalArgumentException("Source repository identity mismatch");
    int contributors = metric(snapshot, Metric.CONTRIBUTORS, current.contributors());
    Integer watchers = metricOrPrevious(snapshot, Metric.WATCHERS, current.watchers());
    repositories.updateStats(
        id,
        remote.description(),
        Math.toIntExact(remote.stars()),
        watchers,
        Math.toIntExact(remote.forks()),
        Math.toIntExact(remote.openIssues()),
        contributors,
        remote.updatedAt(),
        remote.pushedAt(),
        snapshot.latestCommitAt(),
        snapshot.observedAt(),
        remote.archived());
    List<String> topics = remote.topicsOrEmpty();
    repositories.replaceTopics(id, topics);
    ReadmeObservation readme = snapshot.readme();
    String text = readme == null ? null : readme.text();
    CommunityFilesObservation community = snapshot.community();
    CommunityFilesObservation files =
        community == null ? CommunityFilesObservation.empty() : community;
    var previous = repositories.findHealth(id).orElse(RepositoryHealthFacts.empty());
    SocialPreviewObservation preview = snapshot.socialPreview();
    boolean custom =
        preview != null && preview.usesCustomOpenGraphImage() != null
            ? preview.usesCustomOpenGraphImage()
            : previous.hasSocialPreview();
    repositories.upsertHealth(
        id,
        new RepositoryHealthFacts(
            remote.hasHomepage() ? remote.homepage().trim() : null,
            files.hasReadme() || text != null,
            RepositoryHealthEvaluator.readmeHasH1(text),
            RepositoryHealthEvaluator.readmeHasName(text, current.name()),
            files.hasLicense() || remote.hasLicense(),
            community == null ? previous.hasCodeOfConduct() : files.hasCodeOfConduct(),
            community == null ? previous.hasContributing() : files.hasContributing(),
            snapshot.securityPolicyPresent() || previous.hasSecurityPolicy(),
            files.hasIssueTemplate() || snapshot.issueTemplatePresent(),
            community == null ? previous.hasPullRequestTemplate() : files.hasPullRequestTemplate(),
            custom));
    if (snapshot.releaseFetched()) {
      ReleaseObservation release = snapshot.latestRelease();
      repositories.updateLastReleaseAt(id, release == null ? null : release.timestamp());
    }
    return new StatsApplyResult(id, remote, topics);
  }

  @Transactional
  public void upsertOwnerFromObservation(RepositoryObservation remote) {
    if (remote.owner() == null) return;
    var owner = remote.owner();
    owners.upsert(
        Long.parseLong(owner.githubId()),
        owner.login(),
        "Organization".equalsIgnoreCase(owner.type()) ? OwnerType.ORGANIZATION : OwnerType.USER,
        null,
        null);
  }

  public long upsertOwnerReturningId(RepositoryObservation remote) {
    upsertOwnerFromObservation(remote);
    var owner = remote.owner();
    return owners
        .upsert(
            Long.parseLong(owner.githubId()),
            owner.login(),
            "Organization".equalsIgnoreCase(owner.type()) ? OwnerType.ORGANIZATION : OwnerType.USER,
            null,
            null)
        .id();
  }

  private static int metric(Snapshot snapshot, Metric metric, int fallback) {
    Long value = snapshot.metrics().get(metric);
    return value == null ? fallback : Math.toIntExact(value);
  }

  private static Integer metricOrPrevious(Snapshot snapshot, Metric metric, Integer previous) {
    Long value = snapshot.metrics().get(metric);
    if (value == null) {
      return previous;
    }
    return Math.toIntExact(value);
  }
}
