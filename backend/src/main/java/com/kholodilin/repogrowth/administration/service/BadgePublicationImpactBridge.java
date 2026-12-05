package com.kholodilin.repogrowth.administration.service;

import com.kholodilin.repogrowth.administration.model.PublicationModule;
import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import com.kholodilin.repogrowth.common.service.BadgePublicationImpact;
import java.util.List;
import org.springframework.stereotype.Component;

/** Translates administration publication models to the module-neutral badge contract. */
@Component
public class BadgePublicationImpactBridge implements BadgePublicationImpactPort {
  private final BadgePublicationImpact badges;

  public BadgePublicationImpactBridge(BadgePublicationImpact badges) {
    this.badges = badges;
  }

  @Override
  public List<AffectedBadge> findAffected(
      long ownerId,
      long repositoryId,
      PublicationPolicy current,
      PublicationPolicy proposed,
      boolean lockRows) {
    return badges
        .findAffected(ownerId, repositoryId, policy(current), policy(proposed), lockRows)
        .stream()
        .map(badge ->
            new AffectedBadge(
                badge.id(),
                badge.publicId(),
                badge.name(),
                badge.type(),
                badge.version(),
                badge.reasons().stream()
                    .map(reason -> PublicationModule.valueOf(reason.name()))
                    .collect(java.util.stream.Collectors.toUnmodifiableSet())))
        .toList();
  }

  @Override
  public void unpublish(List<BadgeConfirmation> confirmed, long actorId, String changeId) {
    badges.unpublish(
        confirmed.stream()
            .map(value -> new BadgePublicationImpact.Confirmation(value.id(), value.version()))
            .toList(),
        actorId,
        changeId);
  }

  private static BadgePublicationImpact.Policy policy(PublicationPolicy policy) {
    return new BadgePublicationImpact.Policy(
        policy.dashboard(),
        policy.traffic(),
        policy.stats(),
        policy.search(),
        policy.topics(),
        policy.growthEvents());
  }
}
