package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BadgePublicationService {
  private final BadgeJdbcRepository badges;
  private final BadgeAnalyticsJdbcRepository analytics;
  private final BadgeConfigCodec codec;
  private final BadgeConfigValidator validator;
  private final BadgePublicCacheInvalidator caches;

  public BadgePublicationService(
      BadgeJdbcRepository badges,
      BadgeAnalyticsJdbcRepository analytics,
      BadgeConfigCodec codec,
      BadgeConfigValidator validator,
      BadgePublicCacheInvalidator caches) {
    this.badges = badges;
    this.analytics = analytics;
    this.codec = codec;
    this.validator = validator;
    this.caches = caches;
  }

  @Transactional
  public BadgeRecord setPublished(long badgeId, boolean published) {
    BadgeRecord existing =
        badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
    badges.lockOwner(existing.ownerId());
    existing = badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
    if (existing.published() == published) {
      return existing;
    }
    if (published) {
      validator.validate(
          existing.badgeType(),
          codec.read(existing.badgeType(), existing.configJson()),
          existing.ownerId(),
          existing.repositoryId(),
          existing.period());
    }
    BadgeRecord updated =
        badges
            .setPublished(badgeId, published)
            .orElseThrow(() -> ApiException.notFound("Badge not found"));
    caches.afterCommit(List.of(existing.publicId()));
    return updated;
  }

  /** Hard-delete a badge. Public image/redirect URLs return 404 afterwards. */
  @Transactional
  public void deleteBadge(long badgeId) {
    BadgeRecord existing =
        badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
    badges.lockOwner(existing.ownerId());
    existing = badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
    analytics.deleteForBadge(badgeId);
    if (!badges.deleteById(badgeId)) {
      throw ApiException.notFound("Badge not found");
    }
    caches.afterCommit(List.of(existing.publicId()));
  }
}
