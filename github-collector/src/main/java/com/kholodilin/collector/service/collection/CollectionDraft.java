package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.SourceObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.TrafficDay;
import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.CommunityFilesObservation;
import com.kholodilin.collector.model.github.ContributorPage;
import com.kholodilin.collector.model.github.IssueObservation;
import com.kholodilin.collector.model.github.PullObservation;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.SocialPreview;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Mutable collection result assembled before Snapshot projection. */
final class CollectionDraft {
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
