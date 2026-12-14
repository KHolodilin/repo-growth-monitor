package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.CommunityFilesObservation;
import com.kholodilin.collector.model.github.ContributorPage;
import com.kholodilin.collector.model.github.ContributorTotal;
import com.kholodilin.collector.model.github.IssuePage;
import com.kholodilin.collector.model.github.LanguageBreakdown;
import com.kholodilin.collector.model.github.PopularSources;
import com.kholodilin.collector.model.github.PullPage;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.ReleasePage;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryPage;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.model.github.SocialPreview;
import com.kholodilin.collector.model.github.TrafficSeries;

/**
 * Typed GitHub observations consumed by assigned task collectors. The HTTP/JSON implementation
 * stays in {@link AssignedGithubClient}; collectors depend on this contract only.
 */
public interface AssignedGithubSource {
  int maximumPages();

  RepositoryObservation repository(String origin, JobRequest job);

  ContributorPage contributorsPage(String origin, JobRequest job, int page);

  ContributorTotal contributorCount(String origin, JobRequest job);

  ReadmeObservation readme(String origin, JobRequest job);

  SocialPreview socialPreview(String origin, JobRequest job);

  CommunityFilesObservation community(String origin, JobRequest job);

  CommitObservation latestCommit(String origin, JobRequest job);

  ReleaseObservation latestRelease(String origin, JobRequest job);

  boolean contentExists(String origin, JobRequest job, String key, String relativePath);

  IssuePage issuesPage(String origin, JobRequest job, int page);

  PullPage pullsPage(String origin, JobRequest job, int page);

  ReleasePage releasesPage(String origin, JobRequest job, int page);

  CommitObservation readmeCommits(String origin, JobRequest job, String readmeName);

  RepositoryPage accessibleRepositoriesPage(String origin, JobRequest job, int page);

  TrafficSeries views(String origin, JobRequest job);

  TrafficSeries clones(String origin, JobRequest job);

  LanguageBreakdown languages(String origin, JobRequest job);

  PopularSources referrers(String origin, JobRequest job);

  PopularSources popularPaths(String origin, JobRequest job);

  SearchObservation search(String origin, JobRequest job, String checkpointKey);
}
