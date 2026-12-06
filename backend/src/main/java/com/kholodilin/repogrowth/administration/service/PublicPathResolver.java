package com.kholodilin.repogrowth.administration.service;

import com.kholodilin.repogrowth.administration.model.PublicPathResolution;
import com.kholodilin.repogrowth.administration.repository.PublicationJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicRoutes;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.util.List;
import java.util.Map;
import java.util.function.LongPredicate;
import org.springframework.stereotype.Component;

/** Resolves pretty public paths onto canonical published owner/repository identities. */
@Component
public class PublicPathResolver {
  private final PublicationJdbcRepository publication;
  private final PublicationSettings settings;

  public PublicPathResolver(PublicationJdbcRepository publication, PublicationSettings settings) {
    this.publication = publication;
    this.settings = settings;
  }

  public PublicPathResolution resolve(String path, LongPredicate eligible) {
    String[] parts = pathParts(path);
    var owners = ownersFor(parts[0]);
    boolean currentOwner = !publication.findOwnersByLogin(parts[0]).isEmpty();
    if (parts.length == 1) {
      return ownerPath(path, owners);
    }
    return repositoryPath(path, parts, owners, currentOwner, eligible);
  }

  private static String[] pathParts(String path) {
    if (path == null || !path.startsWith("/")) throw missing();
    String clean = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    String[] parts = clean.substring(1).split("/", -1);
    requireValidParts(parts);
    return parts;
  }

  private static void requireValidParts(String[] parts) {
    if (parts.length < 1 || parts.length > 2) throw missing();
    if (!PublicRoutes.owner(parts[0])) throw missing();
    if (parts.length == 2 && !PublicRoutes.repository(parts[1])) throw missing();
  }

  private List<Map<String, Object>> ownersFor(String login) {
    var owners = publication.findOwnersByLogin(login);
    if (!owners.isEmpty()) {
      return owners;
    }
    return publication.findOwnersByAlias(login);
  }

  private PublicPathResolution ownerPath(String path, List<Map<String, Object>> owners) {
    if (owners.isEmpty()) throw missing();
    var owner = owners.getFirst();
    long id = ((Number) owner.get("id")).longValue();
    if (!PublicRoutes.owner((String) owner.get("login"))
        || publication.countEligibleRepositories(id, settings.verificationMaxAge()) == 0)
      throw missing();
    String canonical = "/" + owner.get("login");
    return new PublicPathResolution(id, null, canonical, !path.equals(canonical));
  }

  private PublicPathResolution repositoryPath(
      String path,
      String[] parts,
      List<Map<String, Object>> owners,
      boolean currentOwner,
      LongPredicate eligible) {
    List<Long> ids = repositoryIds(parts, owners, currentOwner);
    if (ids.size() != 1 || !eligible.test(ids.getFirst())) throw missing();
    var target = publication.repositoryCanonicalPathParts(ids.getFirst());
    String canonical = "/" + target.get("login") + "/" + target.get("name");
    return new PublicPathResolution(
        ((Number) target.get("owner_id")).longValue(),
        ids.getFirst(),
        canonical,
        !path.equals(canonical));
  }

  private List<Long> repositoryIds(
      String[] parts, List<Map<String, Object>> owners, boolean currentOwner) {
    List<Long> ids = currentOwnerIds(parts[1], owners, currentOwner);
    // A current canonical entity wins even when unpublished: never fall through to a public alias.
    if (ids.isEmpty()) {
      ids = publication.findRepositoryIdsByPathAlias(parts[0], parts[1]);
    }
    if (!ids.isEmpty() || currentOwner || owners.isEmpty()) {
      return ids;
    }
    long ownerId = ((Number) owners.getFirst().get("id")).longValue();
    ids = publication.findRepositoryIdsByOwnerAndName(ownerId, parts[1]);
    if (!ids.isEmpty()) {
      return ids;
    }
    return publication.findRepositoryIdsByOwnerAndAliasName(ownerId, parts[1]);
  }

  private List<Long> currentOwnerIds(
      String repositoryName, List<Map<String, Object>> owners, boolean currentOwner) {
    if (!currentOwner) {
      return List.of();
    }
    return publication.findRepositoryIdsByOwnerAndName(
        ((Number) owners.getFirst().get("id")).longValue(), repositoryName);
  }

  private static ApiException missing() {
    return ApiException.notFound("Page not found");
  }
}
