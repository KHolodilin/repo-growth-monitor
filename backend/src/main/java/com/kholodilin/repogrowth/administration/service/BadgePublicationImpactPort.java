package com.kholodilin.repogrowth.administration.service;

import com.kholodilin.repogrowth.administration.model.PublicationModule;
import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import java.util.List;
import java.util.Set;

/** Badge-owned integration used to preview and atomically apply publication-policy impact. */
public interface BadgePublicationImpactPort {

  List<AffectedBadge> findAffected(
      long ownerId,
      long repositoryId,
      PublicationPolicy current,
      PublicationPolicy proposed,
      boolean lockRows);

  void unpublish(List<BadgeConfirmation> confirmed, long actorId, String changeId);

  record AffectedBadge(
      long id,
      String publicId,
      String name,
      String type,
      long version,
      Set<PublicationModule> reasons) {
    public AffectedBadge {
      reasons = reasons == null ? Set.of() : Set.copyOf(reasons);
    }

    public BadgeConfirmation confirmation() {
      return new BadgeConfirmation(id, version);
    }
  }

  record BadgeConfirmation(long id, long version) {}
}
