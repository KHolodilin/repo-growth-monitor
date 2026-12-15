package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchCoordinator;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.github.ContributorPage;
import com.kholodilin.collector.model.github.ContributorTotal;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.SocialPreview;
import com.kholodilin.collector.service.ObservationCheckpoint;
import com.kholodilin.collector.service.SharedObservationRegistry;
import com.kholodilin.collector.service.SharedObservationRegistry.Key;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Shared repository core observations used by stats and growth-event collectors. */
@Service
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class RepositoryCoreCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubSource github;
  private final GraphQLRepositoryBatchCoordinator repositoryBatch;
  private final SharedObservationRegistry sharedObservations;

  public RepositoryCoreCollector(
      ObservationCheckpoint checkpoint,
      AssignedGithubSource github,
      SharedObservationRegistry sharedObservations,
      @Autowired(required = false) GraphQLRepositoryBatchCoordinator repositoryBatch) {
    this.checkpoint = checkpoint;
    this.github = github;
    this.repositoryBatch = repositoryBatch;
    this.sharedObservations = sharedObservations;
  }

  public ReadmeObservation collect(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    RepositoryObservation remote =
        checkpoint.get(
            context,
            "repository",
            RepositoryObservation.class,
            () -> loadRepository(origin, job));
    draft.repository = remote;
    draft.metrics.put(Metric.STARS, remote.stars());
    draft.metrics.put(Metric.FORKS, remote.forks());
    if (remote.watchers() != null) {
      draft.metrics.put(Metric.WATCHERS, remote.watchers());
    }
    List<ContributorPage.ContributorEntry> contributors = new ArrayList<>();
    ContributorPage lastContributors = null;
    for (int page = 1; page <= github.maximumPages(); page++) {
      int current = page;
      ContributorPage slice =
          checkpoint.get(
              context,
              "contributors:" + current,
              ContributorPage.class,
              () -> github.contributorsPage(origin, job, current));
      lastContributors = slice;
      contributors.addAll(slice.items());
      if (!slice.hasNext()) {
        break;
      }
    }
    draft.contributors = List.copyOf(contributors);
    draft.contributorLogins =
        contributors.stream()
            .map(ContributorPage.ContributorEntry::login)
            .filter(login -> login != null && !login.isBlank())
            .distinct()
            .sorted()
            .toList();
    ContributorTotal count =
        checkpoint.get(
            context,
            "contributor-count",
            ContributorTotal.class,
            () -> github.contributorCount(origin, job));
    draft.metrics.put(Metric.CONTRIBUTORS, count.total());
    if (lastContributors != null && lastContributors.hasNext()) {
      draft.contributorLogins = null;
    }
    ReadmeObservation readme =
        checkpoint.get(
            context, "readme", ReadmeObservation.class, () -> github.readme(origin, job));
    draft.readme = readme;
    draft.socialPreview =
        checkpoint.get(
            context,
            "social-preview",
            SocialPreview.class,
            () -> github.socialPreview(origin, job));
    return readme;
  }

  /**
   * Loads repository metadata once per access scope so concurrent STATS + GROWTH on one node share
   * a physical GraphQL/REST load (TZ §7.1 / IT28).
   */
  private RepositoryObservation loadRepository(String origin, JobRequest job) {
    if (sharedObservations == null) {
      return fetchRepository(origin, job);
    }
    String access =
        job.authorization() == null
            ? "legacy"
            : job.authorization().context() + "/" + job.authorization().credentialRef();
    String githubId =
        job.repository() == null ? "unknown" : Objects.toString(job.repository().githubId(), "unknown");
    Key key =
        new Key(
            "repository",
            "api.github.com",
            githubId,
            "repository-v1",
            access,
            "rv1",
            "vg1");
    return sharedObservations.joinOrLoad(key, RepositoryObservation.class, () -> fetchRepository(origin, job));
  }

  private RepositoryObservation fetchRepository(String origin, JobRequest job) {
    return repositoryBatch == null
        ? github.repository(origin, job)
        : repositoryBatch.repository(origin, job);
  }

  public boolean contentExistsAny(
      CollectionContext context,
      String origin,
      JobRequest job,
      String keyPrefix,
      List<String> paths) {
    for (String path : paths) {
      String key = keyPrefix + path;
      Boolean exists =
          checkpoint.get(
              context, key, Boolean.class, () -> github.contentExists(origin, job, key, path));
      if (Boolean.TRUE.equals(exists)) {
        return true;
      }
    }
    return false;
  }
}
