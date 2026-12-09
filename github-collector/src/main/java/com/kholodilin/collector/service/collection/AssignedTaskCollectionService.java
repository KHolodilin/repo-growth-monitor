package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.SourceObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.contracts.CollectorProtocol.TrafficDay;
import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.CommunityFilesObservation;
import com.kholodilin.collector.model.github.ContributorPage;
import com.kholodilin.collector.model.github.ContributorTotal;
import com.kholodilin.collector.model.github.IssueObservation;
import com.kholodilin.collector.model.github.IssuePage;
import com.kholodilin.collector.model.github.PopularSources;
import com.kholodilin.collector.model.github.PullObservation;
import com.kholodilin.collector.model.github.PullPage;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.ReleasePage;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryPage;
import com.kholodilin.collector.model.github.SocialPreview;
import com.kholodilin.collector.model.github.TrafficSeries;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Orchestrates assigned GitHub collection: routes each {@link TaskType} to a typed handler, fills a
 * {@link CollectionDraft}, then projects a contract {@link Snapshot}.
 *
 * <p>Spring {@code @Service} with constructor injection of checkpoint, GitHub client, and sibling
 * collectors ({@link AccessCheckCollector}, {@link SearchTaskCollector}). Does not build GitHub
 * URLs or parse GitHub JSON.
 */
@Service
@Slf4j
public final class AssignedTaskCollectionService {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubClient github;
  private final CollectionSnapshotAssembler snapshots;
  private final TaskTypeDispatcher dispatcher;

  /**
   * Wires collaborators for Spring and unit tests. No static factory — inject via this ctor.
   *
   * @param checkpoint per-observation checkpoint store
   * @param github typed GitHub source client
   * @param accessChecks {@code CHECK_GITHUB_ACCESS} collector
   * @param searches {@code SEARCH_QUERY} / {@code TOPIC_WATCH} collector
   */
  public AssignedTaskCollectionService(
      ObservationCheckpoint checkpoint,
      AssignedGithubClient github,
      AccessCheckCollector accessChecks,
      SearchTaskCollector searches) {
    this.checkpoint = Objects.requireNonNull(checkpoint, "checkpoint");
    this.github = Objects.requireNonNull(github, "github");
    Objects.requireNonNull(accessChecks, "accessChecks");
    Objects.requireNonNull(searches, "searches");
    this.snapshots = new CollectionSnapshotAssembler(checkpoint);
    this.dispatcher =
        new TaskTypeDispatcher()
            .put(TaskType.STATS, this::collectStats)
            .put(TaskType.GROWTH_EVENTS, this::collectGrowthEvents)
            .put(TaskType.DISCOVER_REPOSITORIES, this::collectDiscovery)
            .put(TaskType.CHECK_GITHUB_ACCESS, accessChecks::collect)
            .put(TaskType.TRAFFIC, this::collectTraffic)
            .put(TaskType.REFERRERS, this::collectPopularSources)
            .put(TaskType.POPULAR_PATHS, this::collectPopularSources)
            .put(TaskType.SEARCH_QUERY, searches::collect)
            .put(TaskType.TOPIC_WATCH, searches::collect)
            .requireComplete();
  }

  private static final class TrafficAcc {
    Long views;
    Long uniqueViews;
    Long clones;
    Long uniqueClones;
  }

  /**
   * Collects one assigned job into a typed {@link Snapshot}. Downstream handlers own task-specific
   * INFO/ERROR detail; this method logs the dispatch boundary only.
   */
  public Snapshot collect(CollectionContext context, JobRequest job) {
    String origin = context.trustedOrigin();
    String repositoryId = job.repository() == null ? null : job.repository().githubId();
    log.info("Assigned collect start type={} repository={}", job.type(), repositoryId);
    try {
      CollectionDraft draft = new CollectionDraft();
      draft.sourceWindowPages = github.maximumPages();
      dispatcher.dispatch(context, origin, job, draft);
      Snapshot snapshot = snapshots.toSnapshot(context, draft);
      log.info("Assigned collect complete type={} repository={}", job.type(), repositoryId);
      return snapshot;
    } catch (RuntimeException failure) {
      log.error(
          "Assigned collect failed type={} repository={} origin={}",
          job.type(),
          repositoryId,
          origin,
          failure);
      throw failure;
    }
  }

  private void collectStats(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    collectRepositoryCore(context, origin, job, draft);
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
        contentExistsAny(
            context,
            origin,
            job,
            "security:",
            List.of(".github/SECURITY.md", "SECURITY.md", "docs/SECURITY.md"));
    draft.issueTemplatePresent =
        contentExistsAny(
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

  private void collectGrowthEvents(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    ReadmeObservation readme = collectRepositoryCore(context, origin, job, draft);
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

  private ReadmeObservation collectRepositoryCore(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    RepositoryObservation remote =
        checkpoint.get(
            context,
            "repository",
            RepositoryObservation.class,
            () -> github.repository(origin, job));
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

  private void collectDiscovery(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    List<RepositoryObservation> all = new ArrayList<>();
    RepositoryPage last = null;
    for (int page = 1; page <= github.maximumPages(); page++) {
      int current = page;
      RepositoryPage slice =
          checkpoint.get(
              context,
              "accessible-repositories:" + current,
              RepositoryPage.class,
              () -> github.accessibleRepositoriesPage(origin, job, current));
      last = slice;
      all.addAll(slice.items());
      if (!slice.hasNext()) {
        break;
      }
    }
    if (last != null && last.hasNext()) {
      throw new IncompleteObservationException();
    }
    draft.discovered =
        job.repository() == null
            ? List.copyOf(all)
            : all.stream()
                .filter(item ->
                    item.owner() != null
                        && item.owner().login().equalsIgnoreCase(job.repository().owner()))
                .toList();
  }

  private void collectTraffic(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    TrafficSeries views =
        checkpoint.get(context, "views", TrafficSeries.class, () -> github.views(origin, job));
    TrafficSeries clones =
        checkpoint.get(context, "clones", TrafficSeries.class, () -> github.clones(origin, job));
    draft.traffic.addAll(mergeTraffic(views, clones));
  }

  private void collectPopularSources(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    PopularSources popular =
        checkpoint.get(
            context,
            "sources",
            PopularSources.class,
            () ->
                job.type() == TaskType.POPULAR_PATHS
                    ? github.popularPaths(origin, job)
                    : github.referrers(origin, job));
    for (var entry : popular.entries()) {
      draft.sources.add(
          new SourceObservation(entry.key(), entry.title(), entry.count(), entry.uniques()));
    }
  }

  private boolean contentExistsAny(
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

  private static List<TrafficDay> mergeTraffic(TrafficSeries views, TrafficSeries clones) {
    Map<LocalDate, TrafficAcc> days = new TreeMap<>();
    for (var bucket : views.buckets()) {
      TrafficAcc day = days.computeIfAbsent(bucket.date(), k -> new TrafficAcc());
      day.views = bucket.count();
      day.uniqueViews = bucket.uniques();
    }
    for (var bucket : clones.buckets()) {
      TrafficAcc day = days.computeIfAbsent(bucket.date(), k -> new TrafficAcc());
      day.clones = bucket.count();
      day.uniqueClones = bucket.uniques();
    }
    List<TrafficDay> traffic = new ArrayList<>();
    days.forEach((date, day) ->
        traffic.add(
            new TrafficDay(date, day.views, day.uniqueViews, day.clones, day.uniqueClones)));
    return traffic;
  }
}
