package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeKitJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BadgePublicationService {
  private final BadgeJdbcRepository badges;
  private final BadgeKitJdbcRepository kits;
  private final BadgeAnalyticsJdbcRepository analytics;
  private final BadgeImageService images;
  private final AtomicLong publicationRevision;

  public BadgePublicationService(
      BadgeJdbcRepository badges,
      BadgeKitJdbcRepository kits,
      BadgeAnalyticsJdbcRepository analytics,
      BadgeImageService images,
      AtomicLong badgesPublicationRevision) {
    this.badges = badges;
    this.kits = kits;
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

  @Transactional
  public BadgeKitRecord setKitPublished(long kitId, boolean published) {
    BadgeKitRecord existing =
        kits.findById(kitId).orElseThrow(() -> ApiException.notFound("Badge kit not found"));
    BadgeKitRecord updated =
        kits.setPublished(kitId, published)
            .orElseThrow(() -> ApiException.notFound("Badge kit not found"));
    badges.setPublishedForKit(kitId, published);
    publicationRevision.incrementAndGet();
    for (BadgeRecord badge : badges.listByKit(kitId)) {
      images.invalidatePublicId(badge.publicId());
    }
    images.invalidatePublicId(existing.publicId());
    return updated;
  }

  /**
   * Hard-delete a standalone badge. Public image/redirect URLs return 404 afterwards. Kit member
   * badges must be removed via {@link #deleteKit(long)}.
   */
  @Transactional
  public void deleteBadge(long badgeId) {
    BadgeRecord existing =
        badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
    if (existing.kitId() != null) {
      throw ApiException.validation("Kit member badges cannot be deleted individually");
    }
    analytics.deleteForBadge(badgeId);
    kits.deleteBlocksForBadge(badgeId);
    if (!badges.deleteById(badgeId)) {
      throw ApiException.notFound("Badge not found");
    }
    publicationRevision.incrementAndGet();
    images.invalidatePublicId(existing.publicId());
  }

  /** Hard-delete a kit and its member badges. Public URLs for the kit and blocks return 404. */
  @Transactional
  public void deleteKit(long kitId) {
    BadgeKitRecord existing =
        kits.findById(kitId).orElseThrow(() -> ApiException.notFound("Badge kit not found"));
    List<BadgeRecord> members = badges.listByKit(kitId);
    kits.deleteBlocks(kitId);
    for (BadgeRecord badge : members) {
      analytics.deleteForBadge(badge.id());
      badges.deleteById(badge.id());
      images.invalidatePublicId(badge.publicId());
    }
    if (!kits.deleteById(kitId)) {
      throw ApiException.notFound("Badge kit not found");
    }
    publicationRevision.incrementAndGet();
    images.invalidatePublicId(existing.publicId());
  }
}
