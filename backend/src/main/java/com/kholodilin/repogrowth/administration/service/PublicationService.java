package com.kholodilin.repogrowth.administration.service;

import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.repogrowth.administration.model.PublicPathResolution;
import com.kholodilin.repogrowth.administration.model.PublicationModule;
import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import com.kholodilin.repogrowth.administration.repository.PublicationJdbcRepository;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicRoutes;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PublicationService implements PublicationAccess {

  /**
   * @deprecated Prefer {@link PublicationPolicy}. Kept as a stable nested alias for callers.
   */
  public record Policy(
      boolean dashboard, boolean traffic, boolean referrers, boolean paths, boolean topics) {
    public PublicationPolicy toModel() {
      return new PublicationPolicy(dashboard, traffic, referrers, paths, topics);
    }

    public static Policy from(PublicationPolicy policy) {
      return new Policy(
          policy.dashboard(),
          policy.traffic(),
          policy.referrers(),
          policy.paths(),
          policy.topics());
    }
  }

  /**
   * @deprecated Prefer {@link PublicPathResolution}.
   */
  public record Resolved(long ownerId, Long repositoryId, String canonicalPath, boolean redirect) {
    public static Resolved from(PublicPathResolution resolution) {
      return new Resolved(
          resolution.ownerId(),
          resolution.repositoryId(),
          resolution.canonicalPath(),
          resolution.redirect());
    }
  }

  /**
   * @deprecated Prefer {@link PublicationModule}.
   */
  public enum Module {
    DASHBOARD,
    TRAFFIC,
    REFERRERS,
    PATHS,
    TOPICS;

    public PublicationModule toModel() {
      return PublicationModule.valueOf(name());
    }
  }

  private final PublicationJdbcRepository publication;
  private final PublicationSettings settings;
  private final CatalogSnapshotApply catalog;

  public PublicationService(
      PublicationJdbcRepository publication,
      PublicationSettings settings,
      CatalogSnapshotApply catalog) {
    this.publication = publication;
    this.settings = settings;
    this.catalog = catalog;
  }

  @Transactional
  public void publish(long repository, Policy policy) {
    publish(repository, policy.toModel());
  }

  @Transactional
  public void publish(long repository, PublicationPolicy policy) {
    var row =
        publication
            .lockRepositoryPublicationRow(repository)
            .orElseThrow(() -> ApiException.notFound("Repository not found"));
    if (policy.dashboard() && !PublicRoutes.owner((String) row.get("login")))
      throw ApiException.validation("Owner conflicts with reserved public namespace");
    if (policy.dashboard()) {
      Instant checked = (Instant) row.get("visibility_verified_at");
      Instant now = Instant.now();
      if (!"PUBLIC".equals(row.get("visibility"))
          || checked == null
          || checked.plus(settings.verificationMaxAge()).isBefore(now)
          || checked.isAfter(now))
        throw ApiException.validation("Verified public visibility is required before publication");
    }
    publication.updatePublicationFlags(
        repository,
        policy.dashboard(),
        policy.traffic(),
        policy.referrers(),
        policy.paths(),
        policy.topics());
  }

  public boolean eligible(long id) {
    var names = publication.eligibleOwnerLogins(id, settings.verificationMaxAge());
    return !names.isEmpty() && PublicRoutes.owner(names.getFirst());
  }

  public boolean allows(long id, Module module) {
    return allows(id, module.toModel());
  }

  @Override
  public boolean allows(long id, PublicationAccess.Module module) {
    return allows(id, PublicationModule.valueOf(module.name()));
  }

  public boolean allows(long id, PublicationModule module) {
    var names = publication.allowedOwnerLogins(id, module, settings.verificationMaxAge());
    return !names.isEmpty() && PublicRoutes.owner(names.getFirst());
  }

  @Override
  public List<Long> filterReadable(
      Collection<Long> repositoryIds, PublicationAccess.Module module) {
    if (repositoryIds == null || repositoryIds.isEmpty()) {
      return List.of();
    }
    List<Long> visible = new ArrayList<>();
    for (Long id : repositoryIds) {
      if (id != null && allows(id, module)) {
        visible.add(id);
      }
    }
    return List.copyOf(visible);
  }

  @Override
  public PublicationAccess.Resolved resolve(String path) {
    var resolved = resolvePath(path);
    return new PublicationAccess.Resolved(
        resolved.ownerId(), resolved.repositoryId(), resolved.canonicalPath(), resolved.redirect());
  }

  @Override
  public boolean queryEligible(long query) {
    var names = publication.queryEligibleOwnerLogins(query, settings.verificationMaxAge());
    return !names.isEmpty() && PublicRoutes.owner(names.getFirst());
  }

  @Transactional
  public void metadata(long id, RepositoryObservation remote, Instant at) {
    if (!verify(id, remote.githubIdAsLong(), remote.resolvedVisibility(), at)) return;
    if (remote.owner() != null) {
      long ownerId = catalog.upsertOwnerReturningId(remote);
      publication.updateRepositoryOwnerAndName(ownerId, remote.name(), id, remote.githubIdAsLong());
    }
  }

  @Transactional
  public boolean verify(long id, long githubId, String visibility, Instant observedAt) {
    if (!Set.of("PUBLIC", "PRIVATE", "INTERNAL", "DELETED").contains(visibility)
        || observedAt == null
        || observedAt.isAfter(Instant.now().plusSeconds(5)))
      throw ApiException.validation("Invalid metadata verification");
    return publication.updateVisibilityIfFresher(id, githubId, visibility, observedAt);
  }

  /**
   * @deprecated Prefer {@link #resolve(String)} returning {@link PublicationAccess.Resolved}.
   */
  public Resolved resolveLegacy(String path) {
    return Resolved.from(resolvePath(path));
  }

  public PublicPathResolution resolvePath(String path) {
    if (path == null || !path.startsWith("/")) throw missing();
    String clean = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    String[] parts = clean.substring(1).split("/", -1);
    if (parts.length < 1
        || parts.length > 2
        || !PublicRoutes.owner(parts[0])
        || (parts.length == 2 && !PublicRoutes.repository(parts[1]))) throw missing();
    var owners = publication.findOwnersByLogin(parts[0]);
    boolean currentOwner = !owners.isEmpty();
    if (!currentOwner) owners = publication.findOwnersByAlias(parts[0]);
    if (parts.length == 1) {
      if (owners.isEmpty()) throw missing();
      var owner = owners.getFirst();
      long id = ((Number) owner.get("id")).longValue();
      if (!PublicRoutes.owner((String) owner.get("login"))
          || publication.countEligibleRepositories(id, settings.verificationMaxAge()) == 0)
        throw missing();
      String canonical = "/" + owner.get("login");
      return new PublicPathResolution(id, null, canonical, !path.equals(canonical));
    }
    List<Long> ids =
        currentOwner
            ? publication.findRepositoryIdsByOwnerAndName(
                ((Number) owners.getFirst().get("id")).longValue(), parts[1])
            : List.of();
    // A current canonical entity wins even when unpublished: never fall through to a public alias.
    if (ids.isEmpty()) ids = publication.findRepositoryIdsByPathAlias(parts[0], parts[1]);
    if (ids.isEmpty() && !currentOwner && !owners.isEmpty())
      ids =
          publication.findRepositoryIdsByOwnerAndName(
              ((Number) owners.getFirst().get("id")).longValue(), parts[1]);
    if (ids.isEmpty() && !currentOwner && !owners.isEmpty())
      ids =
          publication.findRepositoryIdsByOwnerAndAliasName(
              ((Number) owners.getFirst().get("id")).longValue(), parts[1]);
    if (ids.size() != 1 || !eligible(ids.getFirst())) throw missing();
    var target = publication.repositoryCanonicalPathParts(ids.getFirst());
    String canonical = "/" + target.get("login") + "/" + target.get("name");
    return new PublicPathResolution(
        ((Number) target.get("owner_id")).longValue(),
        ids.getFirst(),
        canonical,
        !path.equals(canonical));
  }

  private ApiException missing() {
    return ApiException.notFound("Page not found");
  }

  public Map<String, Object> adminPublication(long repositoryId) {
    var rows = publication.publicationAdminRow(repositoryId);
    if (rows.isEmpty()) throw ApiException.notFound("Repository not found");
    return rows.getFirst();
  }

  public void lockRepository(long repositoryId) {
    publication.lockRepositoryId(repositoryId);
  }

  public List<Map<String, Object>> lockSearchQuery(long queryId) {
    return publication.lockSearchQueryPublication(queryId);
  }

  public void setSearchQueryPublicEnabled(long queryId, boolean enabled) {
    publication.updateSearchQueryPublicEnabled(queryId, enabled);
  }

  public void audit(
      long actorId,
      String entityType,
      long entityId,
      String beforePolicyJson,
      String afterPolicyJson,
      String requestId) {
    publication.insertPublicationAudit(
        actorId, entityType, entityId, beforePolicyJson, afterPolicyJson, requestId);
  }
}
