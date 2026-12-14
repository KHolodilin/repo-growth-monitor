package com.kholodilin.collector.model;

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

/**
 * Mutable collection assembly carrier filled by assigned collectors before Snapshot projection.
 *
 * <p>Lives in {@code model} (not service): services orchestrate; this type holds assembled state.
 * Protocol-shaped fields are projected onto {@code CollectorProtocol.Snapshot} by the assembler.
 */
public final class CollectionDraft {
  public final Map<Metric, Long> metrics = new EnumMap<>(Metric.class);
  public List<String> contributorLogins;
  public final List<TrafficDay> traffic = new ArrayList<>();
  public final List<SourceObservation> sources = new ArrayList<>();
  public final List<RankedRepository> rankings = new ArrayList<>();
  public Long totalResults;
  public Integer trackedPosition;
  public RepositoryObservation repository;
  public List<RepositoryObservation> discovered = List.of();
  public ReadmeObservation readme;
  public CommunityFilesObservation community;
  public CommitObservation latestCommit;
  public ReleaseObservation latestRelease;
  public boolean releaseFetched;
  public boolean securityPolicyPresent;
  public boolean issueTemplatePresent;
  public SocialPreview socialPreview;
  public List<IssueObservation> issues = List.of();
  public List<PullObservation> pulls = List.of();
  public List<ReleaseObservation> releases = List.of();
  public List<ContributorPage.ContributorEntry> contributors = List.of();
  public CommitObservation readmeCommit;
  public Boolean publicScopeVerified;
  public int sourceWindowPages;
  public CollectorProtocol.LanguageBytesObservation languages;
  public CollectorProtocol.AccessCheckObservation accessCheck;
}
