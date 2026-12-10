package com.kholodilin.repogrowth.catalog.util;

import com.kholodilin.collector.contracts.CollectorProtocol.CommunityFilesObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ReadmeObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.SocialPreviewObservation;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositoryHealthFacts;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthEvaluator;

/** Derives and persists repository health facts from a stats snapshot. */
public final class CatalogHealthFactsApply {
  private CatalogHealthFactsApply() {}

  public static RepositoryHealthFacts compute(
      Repository current, Snapshot snapshot, RepositoryHealthFacts previous) {
    RepositoryObservation remote = snapshot.repository();
    ReadmeObservation readme = snapshot.readme();
    String text = readme == null ? null : readme.text();
    CommunityFilesObservation community = snapshot.community();
    CommunityFilesObservation files =
        community == null ? CommunityFilesObservation.empty() : community;
    SocialPreviewObservation preview = snapshot.socialPreview();
    boolean custom = customSocialPreview(preview, previous);
    return new RepositoryHealthFacts(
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
        custom);
  }

  public static void persist(
      RepositoryJdbcRepository repositories, long id, RepositoryHealthFacts facts) {
    repositories.upsertHealth(id, facts);
  }

  public static void apply(
      RepositoryJdbcRepository repositories,
      long id,
      Repository current,
      Snapshot snapshot,
      RepositoryHealthFacts previous) {
    persist(repositories, id, compute(current, snapshot, previous));
  }

  /** Loads previous facts, computes, and persists. */
  public static void apply(
      RepositoryJdbcRepository repositories, long id, Repository current, Snapshot snapshot) {
    var previous = repositories.findHealth(id).orElse(RepositoryHealthFacts.empty());
    apply(repositories, id, current, snapshot, previous);
  }

  private static boolean customSocialPreview(
      SocialPreviewObservation preview, RepositoryHealthFacts previous) {
    if (preview != null && preview.usesCustomOpenGraphImage() != null) {
      return preview.usesCustomOpenGraphImage();
    }
    return previous.hasSocialPreview();
  }
}
