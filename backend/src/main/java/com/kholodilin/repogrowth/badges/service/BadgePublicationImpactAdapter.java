package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.service.BadgePublicationImpact;
import com.kholodilin.repogrowth.common.service.BadgePublicationImpact.AffectedBadge;
import com.kholodilin.repogrowth.common.service.BadgePublicationImpact.Confirmation;
import com.kholodilin.repogrowth.common.service.BadgePublicationImpact.Policy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Badge-side boundary for repository publication changes. */
@Component
public class BadgePublicationImpactAdapter implements BadgePublicationImpact {
  private final BadgeJdbcRepository badges;
  private final BadgeConfigCodec codec;
  private final BadgePublicationDependencyResolver dependencies;
  private final RepositoryService repositories;
  private final BadgePublicCacheInvalidator caches;
  private final JsonMapper json;

  public BadgePublicationImpactAdapter(
      BadgeJdbcRepository badges,
      BadgeConfigCodec codec,
      BadgePublicationDependencyResolver dependencies,
      RepositoryService repositories,
      BadgePublicCacheInvalidator caches,
      JsonMapper json) {
    this.badges = badges;
    this.codec = codec;
    this.dependencies = dependencies;
    this.repositories = repositories;
    this.caches = caches;
    this.json = json;
  }

  @Override
  public List<AffectedBadge> findAffected(
      long ownerId, long repositoryId, Policy current, Policy proposed, boolean lockRows) {
    if (lockRows) {
      badges.lockOwner(ownerId);
    }
    Repository repository = repositories.get(repositoryId);
    if (repository.ownerId() != ownerId) {
      return List.of();
    }
    List<AffectedBadge> affected = new ArrayList<>();
    for (BadgeRecord badge : badges.listPublishedByOwner(ownerId, lockRows)) {
      BadgeConfig config = codec.read(badge.badgeType(), badge.configJson());
      Set<BadgePublicationDependencyResolver.Module> modules =
          dependencies.affectedModules(
              badge.badgeType(),
              config,
              badge.repositoryId(),
              repository,
              module -> allows(current, module),
              module -> allows(proposed, module));
      if (modules.isEmpty()) {
        continue;
      }
      affected.add(
          new AffectedBadge(
              badge.id(),
              badge.publicId(),
              name(badge),
              badge.badgeType().name(),
              badge.version(),
              modules.stream()
                  .map(module -> BadgePublicationImpact.Module.valueOf(module.name()))
                  .collect(java.util.stream.Collectors.toUnmodifiableSet())));
    }
    return List.copyOf(affected);
  }

  @Override
  public void unpublish(List<Confirmation> confirmed, long actorId, String changeId) {
    List<String> invalidated = new ArrayList<>();
    for (Confirmation confirmation : confirmed) {
      BadgeRecord before =
          badges
              .findById(confirmation.id())
              .orElseThrow(() -> ApiException.conflict("Publication impact changed"));
      BadgeRecord after =
          badges
              .unpublish(confirmation.id(), confirmation.version())
              .orElseThrow(() -> ApiException.conflict("Publication impact changed"));
      badges.insertPublicationAudit(
          actorId,
          after.id(),
          audit(before, true, "REPOSITORY_PUBLICATION_CHANGE"),
          audit(after, false, "REPOSITORY_PUBLICATION_CHANGE"),
          changeId);
      invalidated.add(after.publicId());
    }
    caches.afterCommit(invalidated);
  }

  private String name(BadgeRecord badge) {
    String configured = codec.readName(badge.configJson());
    return configured == null ? badge.publicId() : configured;
  }

  private String audit(BadgeRecord badge, boolean published, String reason) {
    Map<String, Object> value = new LinkedHashMap<>();
    value.put("ownerId", badge.ownerId());
    value.put("repositoryId", badge.repositoryId());
    value.put("published", published);
    value.put("version", badge.version());
    value.put("reason", reason);
    return json.writeValueAsString(value);
  }

  private static boolean allows(Policy policy, BadgePublicationDependencyResolver.Module module) {
    if (!policy.dashboard()) {
      return false;
    }
    return switch (module) {
      case DASHBOARD -> true;
      case TRAFFIC -> policy.traffic();
      case STATS -> policy.stats();
    };
  }
}
