package com.kholodilin.repogrowth.administration.service;

import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.repogrowth.administration.model.PublicPathResolution;
import com.kholodilin.repogrowth.administration.model.PublicationAdminView;
import com.kholodilin.repogrowth.administration.model.PublicationModule;
import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import com.kholodilin.repogrowth.administration.repository.PublicationJdbcRepository;
import com.kholodilin.repogrowth.administration.repository.PublicationJdbcRepository.PublicationRow;
import com.kholodilin.repogrowth.administration.service.BadgePublicationImpactPort.AffectedBadge;
import com.kholodilin.repogrowth.administration.service.BadgePublicationImpactPort.BadgeConfirmation;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicRoutes;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PublicationService implements PublicationAccess {

  /**
   * @deprecated Prefer {@link PublicationPolicy}. Kept as a stable nested alias for callers.
   */
  public record Policy(
      boolean dashboard,
      boolean traffic,
      boolean stats,
      boolean search,
      boolean topics,
      boolean growthEvents) {
    public PublicationPolicy toModel() {
      return new PublicationPolicy(dashboard, traffic, stats, search, topics, growthEvents);
    }

    public static Policy from(PublicationPolicy policy) {
      return new Policy(
          policy.dashboard(),
          policy.traffic(),
          policy.stats(),
          policy.search(),
          policy.topics(),
          policy.growthEvents());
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
    STATS,
    SEARCH,
    TOPICS,
    GROWTH_EVENTS;

    public PublicationModule toModel() {
      return PublicationModule.valueOf(name());
    }
  }

  private final PublicationJdbcRepository publication;
  private final PublicationSettings settings;
  private final CatalogSnapshotApply catalog;
  private final BadgePublicationImpactPort badges;
  private final JsonMapper json;
  private final Clock clock;

  public PublicationService(
      PublicationJdbcRepository publication,
      PublicationSettings settings,
      CatalogSnapshotApply catalog,
      BadgePublicationImpactPort badges,
      JsonMapper json,
      Clock clock) {
    this.publication = publication;
    this.settings = settings;
    this.catalog = catalog;
    this.badges = badges;
    this.json = json;
    this.clock = clock;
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
      Instant now = clock.instant();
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
        policy.stats(),
        policy.search(),
        policy.topics(),
        policy.growthEvents());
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
        || observedAt.isAfter(clock.instant().plusSeconds(5)))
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

  public PublicationAdminView adminPublication(long repositoryId) {
    PublicationRow row =
        publication
            .publicationAdminRow(repositoryId)
            .orElseThrow(() -> ApiException.notFound("Repository not found"));
    PublicationPolicy configured = configured(row);
    List<PublicationAdminView.BlockReason> reasons = blockReasons(row);
    boolean publishable = reasons.isEmpty();
    boolean dashboard = publishable && configured.dashboard();
    PublicationPolicy effective =
        new PublicationPolicy(
            dashboard,
            dashboard && configured.traffic(),
            dashboard && configured.stats(),
            dashboard && configured.search(),
            dashboard && configured.topics(),
            dashboard && configured.growthEvents());
    return new PublicationAdminView(
        row.repositoryId(),
        row.ownerId(),
        row.canonicalPath(),
        row.revision(),
        configured,
        effective,
        row.visibility(),
        row.visibilityVerifiedAt(),
        publishable,
        reasons,
        List.of(
            PublicationAdminView.AllowedAction.PREVIEW_IMPACT,
            PublicationAdminView.AllowedAction.UPDATE));
  }

  public PublicationImpact impact(
      long repositoryId,
      long authorizedOwnerId,
      PublicationPolicy proposed,
      long expectedRevision) {
    PublicationAdminView current = adminPublication(repositoryId);
    requireOwner(current, authorizedOwnerId);
    if (current.revision() != expectedRevision) {
      throw ApiException.conflict("Publication revision conflict");
    }
    List<AffectedBadge> affected =
        badges.findAffected(
            current.ownerId(), repositoryId, current.configured(), requirePolicy(proposed), false);
    return impact(current.revision(), proposed, affected);
  }

  @Transactional
  public PublicationApplyResult apply(
      long repositoryId,
      PublicationPolicy proposed,
      long expectedRevision,
      String expectedFingerprint,
      List<BadgeConfirmation> confirmed,
      long actorId,
      long authorizedOwnerId,
      String requestId) {
    validateRequestId(requestId);
    publication.lockRepositoryId(repositoryId);
    PublicationAdminView before = adminPublication(repositoryId);
    requireOwner(before, authorizedOwnerId);
    if (before.revision() != expectedRevision) {
      throw ApiException.conflict("Publication revision conflict");
    }
    PublicationPolicy normalized = requirePolicy(proposed);
    List<AffectedBadge> affected =
        badges.findAffected(before.ownerId(), repositoryId, before.configured(), normalized, true);
    PublicationImpact recalculated = impact(before.revision(), normalized, affected);
    if (expectedFingerprint == null
        || !MessageDigest.isEqual(
            recalculated.fingerprint().getBytes(StandardCharsets.UTF_8),
            expectedFingerprint.getBytes(StandardCharsets.UTF_8))
        || !confirmations(affected).equals(normalizeConfirmations(confirmed))) {
      throw ApiException.conflict("Publication impact changed");
    }
    publish(repositoryId, normalized);
    badges.unpublish(confirmations(affected), actorId, requestId);
    PublicationAdminView after = adminPublication(repositoryId);
    publication.insertPublicationAudit(
        actorId,
        "REPOSITORY",
        repositoryId,
        json.writeValueAsString(before.configured()),
        json.writeValueAsString(after.configured()),
        requestId);
    return new PublicationApplyResult(after, affected);
  }

  private PublicationImpact impact(
      long revision, PublicationPolicy proposed, List<AffectedBadge> affected) {
    List<AffectedBadge> ordered =
        affected.stream().sorted(java.util.Comparator.comparingLong(AffectedBadge::id)).toList();
    return new PublicationImpact(
        requirePolicy(proposed), revision, ordered, fingerprint(revision, proposed, ordered));
  }

  private String fingerprint(
      long revision, PublicationPolicy proposed, List<AffectedBadge> affected) {
    StringBuilder value = new StringBuilder().append(revision).append('|').append(proposed);
    for (AffectedBadge badge : affected) {
      value
          .append('|')
          .append(badge.id())
          .append(':')
          .append(badge.version())
          .append(':')
          .append(
              badge.reasons().stream()
                  .map(Enum::name)
                  .sorted()
                  .collect(java.util.stream.Collectors.joining(",")));
    }
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 is unavailable", impossible);
    }
  }

  private List<PublicationAdminView.BlockReason> blockReasons(PublicationRow row) {
    List<PublicationAdminView.BlockReason> reasons = new ArrayList<>();
    Instant now = clock.instant();
    if (!PublicRoutes.owner(row.ownerLogin())) {
      reasons.add(PublicationAdminView.BlockReason.RESERVED_PUBLIC_NAMESPACE);
    }
    if (!"PUBLIC".equals(row.visibility())) {
      reasons.add(PublicationAdminView.BlockReason.VISIBILITY_NOT_PUBLIC);
    }
    if (row.visibilityVerifiedAt() == null) {
      reasons.add(PublicationAdminView.BlockReason.VISIBILITY_NOT_VERIFIED);
    } else if (row.visibilityVerifiedAt().isAfter(now)) {
      reasons.add(PublicationAdminView.BlockReason.VISIBILITY_VERIFICATION_IN_FUTURE);
    } else if (row.visibilityVerifiedAt().plus(settings.verificationMaxAge()).isBefore(now)) {
      reasons.add(PublicationAdminView.BlockReason.VISIBILITY_VERIFICATION_EXPIRED);
    }
    return List.copyOf(reasons);
  }

  private static PublicationPolicy configured(PublicationRow row) {
    return new PublicationPolicy(
        row.dashboard(),
        row.traffic(),
        row.stats(),
        row.search(),
        row.topics(),
        row.growthEvents());
  }

  private static PublicationPolicy requirePolicy(PublicationPolicy policy) {
    if (policy == null) {
      throw ApiException.validation("configured is required");
    }
    return policy;
  }

  private static List<BadgeConfirmation> confirmations(List<AffectedBadge> affected) {
    return affected.stream()
        .map(AffectedBadge::confirmation)
        .sorted(java.util.Comparator.comparingLong(BadgeConfirmation::id))
        .toList();
  }

  private static List<BadgeConfirmation> normalizeConfirmations(List<BadgeConfirmation> confirmed) {
    if (confirmed == null) {
      return List.of();
    }
    return confirmed.stream()
        .sorted(java.util.Comparator.comparingLong(BadgeConfirmation::id))
        .toList();
  }

  private static void validateRequestId(String requestId) {
    if (requestId != null && requestId.length() > 128) {
      throw ApiException.validation("Request ID too long");
    }
  }

  private static void requireOwner(PublicationAdminView publication, long authorizedOwnerId) {
    if (publication.ownerId() != authorizedOwnerId) {
      throw ApiException.notFound("Repository not found");
    }
  }

  public record PublicationImpact(
      PublicationPolicy proposed,
      long revision,
      List<AffectedBadge> affectedBadges,
      String fingerprint) {}

  public record PublicationApplyResult(
      PublicationAdminView publication, List<AffectedBadge> unpublishedBadges) {}
}
