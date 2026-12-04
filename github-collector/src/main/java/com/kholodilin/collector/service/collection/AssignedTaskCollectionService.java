package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.SourceObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.contracts.CollectorProtocol.TrafficDay;
import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.model.CollectionContext;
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
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.model.github.SocialPreview;
import com.kholodilin.collector.model.github.TrafficSeries;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;

/**
 * Sequences assigned collection with typed GitHub observations and per-key checkpoints. Does not
 * build GitHub URLs or parse GitHub JSON fields. Fills typed {@link Snapshot} contract fields only.
 */
@RequiredArgsConstructor
public final class AssignedTaskCollectionService {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubClient github;

  private static final class Draft {
    final Map<Metric, Long> metrics = new EnumMap<>(Metric.class);
    List<String> contributorLogins;
    final List<TrafficDay> traffic = new ArrayList<>();
    final List<SourceObservation> sources = new ArrayList<>();
    final List<RankedRepository> rankings = new ArrayList<>();
    Long totalResults;
    Integer trackedPosition;
    RepositoryObservation repository;
    List<RepositoryObservation> discovered = List.of();
    ReadmeObservation readme;
    CommunityFilesObservation community;
    CommitObservation latestCommit;
    ReleaseObservation latestRelease;
    boolean releaseFetched;
    boolean securityPolicyPresent;
    boolean issueTemplatePresent;
    SocialPreview socialPreview;
    List<IssueObservation> issues = List.of();
    List<PullObservation> pulls = List.of();
    List<ReleaseObservation> releases = List.of();
    List<ContributorPage.ContributorEntry> contributors = List.of();
    CommitObservation readmeCommit;
    Boolean publicScopeVerified;
    int sourceWindowPages;
    CollectorProtocol.AccessCheckObservation accessCheck;
  }

  private static final class TrafficAcc {
    Long views;
    Long uniqueViews;
    Long clones;
    Long uniqueClones;
  }

  public Snapshot collect(CollectionContext context, JobRequest job) {
    String origin = context.trustedOrigin();
    Draft draft = new Draft();
    draft.sourceWindowPages = github.maximumPages();
    switch (job.type()) {
      case STATS -> collectStats(context, origin, job, draft);
      case GROWTH_EVENTS -> collectGrowthEvents(context, origin, job, draft);
      case DISCOVER_REPOSITORIES -> collectDiscovery(context, origin, job, draft);
      case CHECK_GITHUB_ACCESS -> collectAccessCheck(context, origin, job, draft);
      case TRAFFIC -> collectTraffic(context, origin, job, draft);
      case REFERRERS, POPULAR_PATHS -> collectPopularSources(context, origin, job, draft);
      case SEARCH_QUERY, TOPIC_WATCH -> collectSearch(context, origin, job, draft);
    }
    return toSnapshot(context, draft);
  }

  private Snapshot toSnapshot(CollectionContext context, Draft draft) {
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
        draft.repository == null ? null : toContractRepository(draft.repository),
        draft.discovered.stream().map(this::toContractRepository).toList(),
        draft.readme == null || !draft.readme.present()
            ? null
            : new CollectorProtocol.ReadmeObservation(
                draft.readme.name(), draft.readme.sha(), draft.readme.text()),
        draft.community == null || !draft.community.present()
            ? null
            : new CollectorProtocol.CommunityFilesObservation(
                draft.community.hasReadme(),
                draft.community.hasLicense(),
                draft.community.hasCodeOfConduct(),
                draft.community.hasContributing(),
                draft.community.hasIssueTemplate(),
                draft.community.hasPullRequestTemplate()),
        draft.latestCommit == null ? null : draft.latestCommit.committedAt(),
        draft.latestRelease == null || !draft.latestRelease.present()
            ? null
            : toContractRelease(draft.latestRelease),
        draft.releaseFetched,
        draft.securityPolicyPresent,
        draft.issueTemplatePresent,
        draft.socialPreview == null || !draft.socialPreview.usable()
            ? null
            : new CollectorProtocol.SocialPreviewObservation(
                draft.socialPreview.usesCustomOpenGraphImage(),
                draft.socialPreview.openGraphImageUrl()),
        draft.issues.stream().map(this::toContractIssue).toList(),
        draft.pulls.stream().map(this::toContractPull).toList(),
        draft.releases.stream()
            .filter(ReleaseObservation::present)
            .map(this::toContractRelease)
            .toList(),
        draft.contributors.stream()
            .map(c -> new CollectorProtocol.ContributorObservation(c.login(), c.type()))
            .toList(),
        draft.readmeCommit == null ? null : draft.readmeCommit.committedAt(),
        draft.publicScopeVerified,
        draft.sourceWindowPages,
        List.of(),
        draft.accessCheck);
  }

  private void collectAccessCheck(
      CollectionContext context, String origin, JobRequest job, Draft draft) {
    String ownerLogin = job.parameters().query();
    List<RepositoryObservation> owned = new ArrayList<>();
    RepositoryPage last = null;
    for (int page = 1; page <= github.maximumPages(); page++) {
      int current = page;
      RepositoryPage slice =
          checkpoint.get(
              context,
              "access-check-repos:" + current,
              RepositoryPage.class,
              () -> github.accessibleRepositoriesPage(origin, job, current));
      last = slice;
      for (RepositoryObservation item : slice.items()) {
        if (item.owner() != null && item.owner().login().equalsIgnoreCase(ownerLogin)) {
          owned.add(item);
        }
      }
      if (!slice.hasNext()) break;
    }
    if (last != null && last.hasNext()) throw new IncompleteObservationException();
    if (owned.isEmpty()) {
      draft.accessCheck =
          new CollectorProtocol.AccessCheckObservation(
              "NO_REPOS",
              "Token accepted. Traffic access has not been checked yet.",
              0,
              0,
              true);
      return;
    }
    int trafficOk = 0;
    int checked = 0;
    int permissionDenied = 0;
    for (RepositoryObservation repo : owned) {
      if (checked >= 3) break;
      JobRequest probe =
          new JobRequest(
              job.schemaVersion(),
              job.requestId(),
              job.jobId(),
              job.attemptId(),
              TaskType.TRAFFIC,
              new CollectorProtocol.RepositoryTarget(
                  repo.githubId(), repo.owner().login(), repo.name()),
              job.businessDate(),
              job.configurationRevision(),
              CollectorProtocol.Parameters.repository(),
              job.destinationRef(),
              job.deadlineAt(),
              job.authorization());
      checked++;
      try {
        checkpoint.get(
            context,
            "access-check-views:" + repo.githubId(),
            TrafficSeries.class,
            () -> github.views(origin, probe));
        trafficOk++;
      } catch (RuntimeException ex) {
        String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
        if (message.contains("403") || message.contains("permission")) {
          permissionDenied++;
        } else if (message.contains("401") || message.contains("bad credentials")) {
          draft.accessCheck =
              new CollectorProtocol.AccessCheckObservation(
                  "TOKEN_REJECTED",
                  "GitHub rejected the token.",
                  checked,
                  trafficOk,
                  false);
          return;
        } else if (message.contains("rate limit") || message.contains("403")) {
          // fall through; classified below
        } else {
          throw ex;
        }
      }
    }
    if (trafficOk == checked) {
      draft.accessCheck =
          new CollectorProtocol.AccessCheckObservation(
              "SUCCESS",
              "Last check successful. GitHub accepted the token. Access checks completed.",
              checked,
              trafficOk,
              true);
    } else if (permissionDenied > 0) {
      draft.accessCheck =
          new CollectorProtocol.AccessCheckObservation(
              "PARTIAL",
              "Token authenticated, but Administration: Read appears incomplete for traffic.",
              checked,
              trafficOk,
              true);
    } else {
      draft.accessCheck =
          new CollectorProtocol.AccessCheckObservation(
              "PARTIAL",
              "Token authenticated, but traffic access is incomplete for some repositories.",
              checked,
              trafficOk,
              true);
    }
  }

  private void collectStats(CollectionContext context, String origin, JobRequest job, Draft draft) {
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
      CollectionContext context, String origin, JobRequest job, Draft draft) {
    ReadmeObservation readme = collectRepositoryCore(context, origin, job, draft);
    draft.issues = collectIssues(context, origin, job);
    draft.pulls = collectPulls(context, origin, job);
    draft.releases = collectReleases(context, origin, job);
    if (readme.present() && readme.name() != null)
      draft.readmeCommit =
          checkpoint.get(
              context,
              "readme-commit",
              CommitObservation.class,
              () -> github.readmeCommits(origin, job, readme.name()));
  }

  private ReadmeObservation collectRepositoryCore(
      CollectionContext context, String origin, JobRequest job, Draft draft) {
    RepositoryObservation remote =
        checkpoint.get(
            context,
            "repository",
            RepositoryObservation.class,
            () -> github.repository(origin, job));
    draft.repository = remote;
    draft.metrics.put(Metric.STARS, remote.stars());
    draft.metrics.put(Metric.FORKS, remote.forks());
    if (remote.watchers() != null) draft.metrics.put(Metric.WATCHERS, remote.watchers());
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
      if (!slice.hasNext()) break;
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
    if (lastContributors != null && lastContributors.hasNext()) draft.contributorLogins = null;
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
      CollectionContext context, String origin, JobRequest job, Draft draft) {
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
      if (!slice.hasNext()) break;
    }
    if (last != null && last.hasNext()) throw new IncompleteObservationException();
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
      CollectionContext context, String origin, JobRequest job, Draft draft) {
    TrafficSeries views =
        checkpoint.get(context, "views", TrafficSeries.class, () -> github.views(origin, job));
    TrafficSeries clones =
        checkpoint.get(context, "clones", TrafficSeries.class, () -> github.clones(origin, job));
    draft.traffic.addAll(mergeTraffic(views, clones));
  }

  private void collectPopularSources(
      CollectionContext context, String origin, JobRequest job, Draft draft) {
    PopularSources popular =
        checkpoint.get(
            context,
            "sources",
            PopularSources.class,
            () ->
                job.type() == TaskType.POPULAR_PATHS
                    ? github.popularPaths(origin, job)
                    : github.referrers(origin, job));
    for (var entry : popular.entries())
      draft.sources.add(
          new SourceObservation(entry.key(), entry.title(), entry.count(), entry.uniques()));
  }

  private void collectSearch(
      CollectionContext context, String origin, JobRequest job, Draft draft) {
    int limit = job.parameters().resultLimit() == null ? 50 : job.parameters().resultLimit();
    SearchObservation data =
        checkpoint.get(
            context, "search", SearchObservation.class, () -> github.search(origin, job, "search"));
    draft.totalResults = data.totalCount();
    draft.trackedPosition = data.trackedPosition();
    if (draft.trackedPosition == null) {
      if (data.incompleteResults() || data.items().size() < Math.min(limit, draft.totalResults)) {
        checkpoint.invalidate(context, "search");
        throw new IncompleteObservationException();
      }
      data =
          checkpoint.get(
              context,
              "search-confirmation",
              SearchObservation.class,
              () -> github.search(origin, job, "search-confirmation"));
      draft.totalResults = data.totalCount();
      draft.trackedPosition = data.trackedPosition();
      if (draft.trackedPosition == null
          && (data.incompleteResults()
              || data.items().size() < Math.min(limit, draft.totalResults))) {
        checkpoint.invalidate(context, "search-confirmation");
        throw new IncompleteObservationException();
      }
    }
    int rank = 1;
    for (var hit : data.items())
      draft.rankings.add(
          new RankedRepository(
              hit.id(),
              hit.fullName(),
              rank++,
              hit.stars(),
              hit.forks(),
              hit.ownerLogin(),
              hit.language(),
              hit.description(),
              hit.htmlUrl(),
              hit.createdAt(),
              hit.updatedAt(),
              hit.pushedAt(),
              hit.knownPublic()));
    draft.publicScopeVerified = job.parameters().publicOnly() && data.allPublic();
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
      if (Boolean.TRUE.equals(exists)) return true;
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
      if (!slice.hasNext()) break;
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
      if (!slice.hasNext()) break;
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
      if (!slice.hasNext()) break;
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

  private CollectorProtocol.RepositoryObservation toContractRepository(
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

  private CollectorProtocol.ReleaseObservation toContractRelease(ReleaseObservation release) {
    return new CollectorProtocol.ReleaseObservation(
        release.id(),
        release.draft(),
        release.tagName(),
        release.name(),
        release.htmlUrl(),
        release.publishedAt(),
        release.createdAt());
  }

  private CollectorProtocol.IssueObservation toContractIssue(IssueObservation issue) {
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

  private CollectorProtocol.PullObservation toContractPull(PullObservation pull) {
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
