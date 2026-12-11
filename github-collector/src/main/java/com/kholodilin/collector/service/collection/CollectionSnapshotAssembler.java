package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.github.IssueObservation;
import com.kholodilin.collector.model.github.PullObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Projects a mutable {@link CollectionDraft} onto the immutable collector {@link Snapshot}
 * contract, mapping GitHub model types to protocol DTOs.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class CollectionSnapshotAssembler {
  private final ObservationCheckpoint checkpoint;

  public Snapshot toSnapshot(CollectionContext context, CollectionDraft draft) {
    return new Snapshot(
        checkpoint.observedAt(context),
        true,
        draft.metrics,
        draft.contributorLogins,
        draft.traffic,
        draft.sources,
        draft.rankings,
        draft.totalResults,
        draft.trackedPosition,
        repository(draft),
        draft.discovered.stream().map(CollectionSnapshotAssembler::toContractRepository).toList(),
        readme(draft),
        community(draft),
        committedAt(draft.latestCommit),
        release(draft.latestRelease),
        draft.releaseFetched,
        draft.securityPolicyPresent,
        draft.issueTemplatePresent,
        social(draft),
        draft.issues.stream().map(CollectionSnapshotAssembler::toContractIssue).toList(),
        draft.pulls.stream().map(CollectionSnapshotAssembler::toContractPull).toList(),
        releases(draft),
        contributors(draft),
        committedAt(draft.readmeCommit),
        draft.publicScopeVerified,
        draft.sourceWindowPages,
        List.of(),
        draft.languages,
        draft.accessCheck);
  }

  private static CollectorProtocol.RepositoryObservation repository(CollectionDraft draft) {
    return draft.repository == null ? null : toContractRepository(draft.repository);
  }

  private static Instant committedAt(
      com.kholodilin.collector.model.github.CommitObservation commit) {
    return commit == null ? null : commit.committedAt();
  }

  private static CollectorProtocol.ReleaseObservation release(ReleaseObservation release) {
    return release == null || !release.present() ? null : toContractRelease(release);
  }

  private static List<CollectorProtocol.ReleaseObservation> releases(CollectionDraft draft) {
    return draft.releases.stream()
        .filter(ReleaseObservation::present)
        .map(CollectionSnapshotAssembler::toContractRelease)
        .toList();
  }

  private static List<CollectorProtocol.ContributorObservation> contributors(
      CollectionDraft draft) {
    return draft.contributors.stream()
        .map(c -> new CollectorProtocol.ContributorObservation(c.login(), c.type()))
        .toList();
  }

  private static CollectorProtocol.ReadmeObservation readme(CollectionDraft draft) {
    if (draft.readme == null || !draft.readme.present()) {
      return null;
    }
    return new CollectorProtocol.ReadmeObservation(
        draft.readme.name(), draft.readme.sha(), draft.readme.text());
  }

  private static CollectorProtocol.CommunityFilesObservation community(CollectionDraft draft) {
    if (draft.community == null || !draft.community.present()) {
      return null;
    }
    return new CollectorProtocol.CommunityFilesObservation(
        draft.community.hasReadme(),
        draft.community.hasLicense(),
        draft.community.hasCodeOfConduct(),
        draft.community.hasContributing(),
        draft.community.hasIssueTemplate(),
        draft.community.hasPullRequestTemplate());
  }

  private static CollectorProtocol.SocialPreviewObservation social(CollectionDraft draft) {
    if (draft.socialPreview == null || !draft.socialPreview.usable()) {
      return null;
    }
    return new CollectorProtocol.SocialPreviewObservation(
        draft.socialPreview.usesCustomOpenGraphImage(), draft.socialPreview.openGraphImageUrl());
  }

  private static CollectorProtocol.RepositoryObservation toContractRepository(
      RepositoryObservation remote) {
    CollectorProtocol.OwnerObservation owner =
        remote.owner() == null
            ? null
            : new CollectorProtocol.OwnerObservation(
                remote.owner().githubId(),
                remote.owner().login(),
                remote.owner().type(),
                remote.owner().avatarUrl(),
                remote.owner().htmlUrl());
    return new CollectorProtocol.RepositoryObservation(
        remote.githubId(),
        remote.name(),
        remote.fullName(),
        remote.description(),
        remote.privateRepository(),
        remote.visibility(),
        remote.defaultBranch(),
        remote.language(),
        remote.fork(),
        remote.archived(),
        remote.stars(),
        remote.watchers(),
        remote.forks(),
        remote.openIssues(),
        remote.htmlUrl(),
        remote.createdAt(),
        remote.updatedAt(),
        remote.pushedAt(),
        owner,
        remote.topics(),
        remote.homepage(),
        remote.licenseKey());
  }

  private static CollectorProtocol.ReleaseObservation toContractRelease(
      ReleaseObservation release) {
    return new CollectorProtocol.ReleaseObservation(
        release.id(),
        release.draft(),
        release.tagName(),
        release.name(),
        release.htmlUrl(),
        release.publishedAt(),
        release.createdAt());
  }

  private static CollectorProtocol.IssueObservation toContractIssue(IssueObservation issue) {
    return new CollectorProtocol.IssueObservation(
        issue.id(),
        issue.title(),
        issue.state(),
        issue.htmlUrl(),
        issue.createdAt(),
        issue.actorLogin(),
        issue.actorType(),
        issue.pullRequest(),
        issue.goodFirstIssue());
  }

  private static CollectorProtocol.PullObservation toContractPull(PullObservation pull) {
    return new CollectorProtocol.PullObservation(
        pull.id(),
        pull.title(),
        pull.htmlUrl(),
        pull.createdAt(),
        pull.mergedAt(),
        pull.actorLogin(),
        pull.actorType(),
        pull.merged());
  }
}
