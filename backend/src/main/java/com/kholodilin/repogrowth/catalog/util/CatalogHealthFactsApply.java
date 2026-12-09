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

/** Persists repository health facts derived from a stats snapshot. */
public final class CatalogHealthFactsApply {
  private CatalogHealthFactsApply() {}

  public static void apply(
      RepositoryJdbcRepository repositories, long id, Repository current, Snapshot snapshot) {
    RepositoryObservation remote = snapshot.repository();
    ReadmeObservation readme = snapshot.readme();
    String text = readme == null ? null : readme.text();
    CommunityFilesObservation community = snapshot.community();
    CommunityFilesObservation files =
        community == null ? CommunityFilesObservation.empty() : community;
    var previous = repositories.findHealth(id).orElse(RepositoryHealthFacts.empty());
    SocialPreviewObservation preview = snapshot.socialPreview();
    boolean custom = customSocialPreview(preview, previous);
    repositories.upsertHealth(
        id,
        new RepositoryHealthFacts(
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
            custom));
  }

  private static boolean customSocialPreview(
      SocialPreviewObservation preview, RepositoryHealthFacts previous) {
    if (preview != null && preview.usesCustomOpenGraphImage() != null) {
      return preview.usesCustomOpenGraphImage();
    }
    return previous.hasSocialPreview();
  }
}
