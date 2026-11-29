package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeKitJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BadgePublicationService {
  private final BadgeJdbcRepository badges;
  private final BadgeKitJdbcRepository kits;
  private final BadgeImageService images;
  private final AtomicLong publicationRevision;

  public BadgePublicationService(
      BadgeJdbcRepository badges,
      BadgeKitJdbcRepository kits,
      BadgeImageService images,
      AtomicLong badgesPublicationRevision) {
    this.badges = badges;
    this.kits = kits;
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
}
