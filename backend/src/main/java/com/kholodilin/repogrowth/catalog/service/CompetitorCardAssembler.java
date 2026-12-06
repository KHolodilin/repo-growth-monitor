package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.catalog.model.CompetitorProfile;
import com.kholodilin.repogrowth.catalog.model.RepositoryHealthFacts;
import com.kholodilin.repogrowth.catalog.repository.CompetitorProfileJdbcRepository;
import com.kholodilin.repogrowth.catalog.service.CompetitorCard.CompetitorPoint;
import java.util.List;
import org.springframework.stereotype.Service;

/** Catalog-owned competitor card assembly shared by search and topics. */
@Service
public class CompetitorCardAssembler {
  private final CompetitorProfileJdbcRepository profileRepository;
  private final RepositoryHealthEvaluator healthEvaluator;

  public CompetitorCardAssembler(
      CompetitorProfileJdbcRepository profileRepository,
      RepositoryHealthEvaluator healthEvaluator) {
    this.profileRepository = profileRepository;
    this.healthEvaluator = healthEvaluator;
  }

  public CompetitorCard assemble(
      long githubRepositoryId, String snapshotName, List<CompetitorPoint> points) {
    CompetitorProfile profile =
        profileRepository
            .find(githubRepositoryId)
            .orElseGet(() -> stubProfile(githubRepositoryId, snapshotName));
    RepositoryHealthFacts facts =
        new RepositoryHealthFacts(
            profile.homepage(),
            profile.hasReadme(),
            profile.readmeHasH1(),
            profile.readmeHasName(),
            profile.hasLicense(),
            false,
            false,
            false,
            false,
            false,
            profile.hasSocialPreview());
    return new CompetitorCard(
        githubRepositoryId,
        profile.fullName(),
        profile.description(),
        profile.htmlUrl(),
        profile.topics(),
        healthEvaluator.competitorDiscoverability(
            profile.description(),
            profile.topics().size(),
            profile.archived(),
            profile.lastCommitAt(),
            profile.lastReleaseAt(),
            facts),
        points);
  }

  private static CompetitorProfile stubProfile(long githubRepositoryId, String snapshotName) {
    return new CompetitorProfile(
        githubRepositoryId,
        snapshotName,
        null,
        null,
        List.of(),
        null,
        false,
        null,
        null,
        false,
        false,
        false,
        false,
        false,
        null);
  }
}
