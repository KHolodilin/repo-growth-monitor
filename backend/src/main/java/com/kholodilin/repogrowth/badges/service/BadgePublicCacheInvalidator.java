package com.kholodilin.repogrowth.badges.service;

import com.github.benmanes.caffeine.cache.LoadingCache;
import com.kholodilin.repogrowth.badges.model.BadgeSvgCacheKey;
import com.kholodilin.repogrowth.badges.model.CachedSvg;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Invalidates application-managed public badge projections only after their transaction commits.
 */
@Component
public class BadgePublicCacheInvalidator {
  private final LoadingCache<BadgeSvgCacheKey, CachedSvg> images;
  private final AtomicLong publicationRevision;

  public BadgePublicCacheInvalidator(
      LoadingCache<BadgeSvgCacheKey, CachedSvg> badgeSvgCache,
      AtomicLong badgesPublicationRevision) {
    this.images = badgeSvgCache;
    this.publicationRevision = badgesPublicationRevision;
  }

  public void afterCommit(Collection<String> publicIds) {
    Set<String> ids = Set.copyOf(new LinkedHashSet<>(publicIds));
    if (ids.isEmpty()) {
      return;
    }
    Runnable invalidate =
        () -> {
          publicationRevision.incrementAndGet();
          images.asMap().keySet().removeIf(key -> ids.contains(key.publicId()));
        };
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      invalidate.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            invalidate.run();
          }
        });
  }
}
