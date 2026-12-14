package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.IssueObservation;
import com.kholodilin.collector.model.github.IssuePage;
import com.kholodilin.collector.model.github.PullObservation;
import com.kholodilin.collector.model.github.PullPage;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.ReleasePage;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** {@code GROWTH_EVENTS} collector. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GrowthEventsTaskCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubSource github;
  private final RepositoryCoreCollector repositoryCore;

  public void collect(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    ReadmeObservation readme = repositoryCore.collect(context, origin, job, draft);
    draft.issues = collectIssues(context, origin, job);
    draft.pulls = collectPulls(context, origin, job);
    draft.releases = collectReleases(context, origin, job);
    if (readme.present() && readme.name() != null) {
      draft.readmeCommit =
          checkpoint.get(
              context,
              "readme-commit",
              CommitObservation.class,
              () -> github.readmeCommits(origin, job, readme.name()));
    }
  }

  private List<IssueObservation> collectIssues(
      CollectionContext context, String origin, JobRequest job) {
    List<IssueObservation> items = new ArrayList<>();
    for (int page = 1; page <= github.maximumPages(); page++) {
      int current = page;
      IssuePage slice =
          checkpoint.get(
              context,
              "issues:" + current,
              IssuePage.class,
              () -> github.issuesPage(origin, job, current));
      items.addAll(slice.items());
      if (!slice.hasNext()) {
        break;
      }
    }
    return List.copyOf(items);
  }

  private List<PullObservation> collectPulls(
      CollectionContext context, String origin, JobRequest job) {
    List<PullObservation> items = new ArrayList<>();
    for (int page = 1; page <= github.maximumPages(); page++) {
      int current = page;
      PullPage slice =
          checkpoint.get(
              context,
              "pulls:" + current,
              PullPage.class,
              () -> github.pullsPage(origin, job, current));
      items.addAll(slice.items());
      if (!slice.hasNext()) {
        break;
      }
    }
    return List.copyOf(items);
  }

  private List<ReleaseObservation> collectReleases(
      CollectionContext context, String origin, JobRequest job) {
    List<ReleaseObservation> items = new ArrayList<>();
    for (int page = 1; page <= github.maximumPages(); page++) {
      int current = page;
      ReleasePage slice =
          checkpoint.get(
              context,
              "releases:" + current,
              ReleasePage.class,
              () -> github.releasesPage(origin, job, current));
      items.addAll(slice.items());
      if (!slice.hasNext()) {
        break;
      }
    }
    return List.copyOf(items);
  }
}
