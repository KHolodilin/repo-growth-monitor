package com.kholodilin.repogrowth.common.service;

import java.util.List;
import java.util.Set;

/** Module-neutral contract between repository publication and public badge projection. */
public interface BadgePublicationImpact {
  List<AffectedBadge> findAffected(
      long ownerId, long repositoryId, Policy current, Policy proposed, boolean lockRows);

  void unpublish(List<Confirmation> confirmed, long actorId, String changeId);

  enum Module {
    DASHBOARD,
    TRAFFIC,
    STATS,
    SEARCH,
    TOPICS,
    GROWTH_EVENTS
  }

  record Policy(
      boolean dashboard,
      boolean traffic,
      boolean stats,
      boolean search,
      boolean topics,
      boolean growthEvents) {}

  record AffectedBadge(
      long id, String publicId, String name, String type, long version, Set<Module> reasons) {
    public AffectedBadge {
      reasons = reasons == null ? Set.of() : Set.copyOf(reasons);
    }

    public Confirmation confirmation() {
      return new Confirmation(id, version);
    }
  }

  record Confirmation(long id, long version) {}
}
