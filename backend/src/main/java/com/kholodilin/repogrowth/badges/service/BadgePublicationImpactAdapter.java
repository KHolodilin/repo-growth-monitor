package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import com.kholodilin.repogrowth.administration.service.BadgePublicationImpactPort;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Badge-side boundary for repository publication changes.
 *
 * <p>The exact typed-config dependency resolver and cache invalidation workflow are implemented in
 * the badge-focused pass. Keeping this adapter in badges avoids an administration-to-badges package
 * dependency while the administration API is introduced.
 */
@Component
public class BadgePublicationImpactAdapter implements BadgePublicationImpactPort {

  @Override
  public List<AffectedBadge> findAffected(
      long ownerId,
      long repositoryId,
      PublicationPolicy current,
      PublicationPolicy proposed,
      boolean lockRows) {
    return List.of();
  }

  @Override
  public void unpublish(List<BadgeConfirmation> confirmed, long actorId, String changeId) {
    // Exact badge resolution is intentionally supplied by the badge-focused implementation pass.
  }
}
