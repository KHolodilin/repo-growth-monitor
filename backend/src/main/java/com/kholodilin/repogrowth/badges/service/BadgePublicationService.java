package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BadgePublicationService {
  private final BadgeJdbcRepository badges;
  private final BadgeAnalyticsJdbcRepository analytics;
  private final BadgeImageService images;
  private final AtomicLong publicationRevision;

  public BadgePublicationService(
      BadgeJdbcRepository badges,
      BadgeAnalyticsJdbcRepository analytics,
      BadgeImageService images,
      AtomicLong badgesPublicationRevision) {
    this.badges = badges;
    this.analytics = analytics;
    this.images = images;
    this.publicationRevision = badgesPublicationRevision;
  }

  @Transactional
  public BadgeRecord setPublished(long badgeId, boolean published) {
    BadgeRecord existing =
        badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
    BadgeRecord updated =
        badges
            .setPublished(badgeId, published)
            .orElseThrow(() -> ApiException.notFound("Badge not found"));
    publicationRevision.incrementAndGet();
    images.invalidatePublicId(existing.publicId());
    return updated;
  }

  /** Hard-delete a badge. Public image/redirect URLs return 404 afterwards. */
  @Transactional
  public void deleteBadge(long badgeId) {
    BadgeRecord existing =
        badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
    analytics.deleteForBadge(badgeId);
    if (!badges.deleteById(badgeId)) {
      throw ApiException.notFound("Badge not found");
    }
    publicationRevision.incrementAndGet();
    images.invalidatePublicId(existing.publicId());
  }
}
