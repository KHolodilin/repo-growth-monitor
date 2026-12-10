package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.CommunityFilesObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** {@code STATS} collector. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class StatsTaskCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubClient github;
  private final RepositoryCoreCollector repositoryCore;

  public void collect(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    repositoryCore.collect(context, origin, job, draft);
    draft.community =
        checkpoint.get(
            context,
            "community",
            CommunityFilesObservation.class,
            () -> github.community(origin, job));
    draft.latestCommit =
        checkpoint.get(
            context,
            "latest-commit",
            CommitObservation.class,
            () -> github.latestCommit(origin, job));
    draft.latestRelease =
        checkpoint.get(
            context,
            "latest-release",
            ReleaseObservation.class,
            () -> github.latestRelease(origin, job));
    draft.releaseFetched = true;
    draft.securityPolicyPresent =
        repositoryCore.contentExistsAny(
            context,
            origin,
            job,
            "security:",
            List.of(".github/SECURITY.md", "SECURITY.md", "docs/SECURITY.md"));
    draft.issueTemplatePresent =
        repositoryCore.contentExistsAny(
            context,
            origin,
            job,
            "issue-template:",
            List.of(
                ".github/ISSUE_TEMPLATE",
                ".github/ISSUE_TEMPLATE.md",
                "ISSUE_TEMPLATE.md",
                "docs/ISSUE_TEMPLATE.md"));
  }
}
