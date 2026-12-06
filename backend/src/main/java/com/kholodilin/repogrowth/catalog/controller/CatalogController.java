package com.kholodilin.repogrowth.catalog.controller;

import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositorySignals;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.CatalogResourceAccess;
import com.kholodilin.repogrowth.catalog.service.OwnerDirectoryService;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthResponse;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.ApiSurface;
import com.kholodilin.repogrowth.common.model.page.CursorPage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unified catalog resource reads ({@link ApiSurface#RESOURCE}). Exact {@code login}/{@code name}
 * filters support F5 without localStorage; internal IDs are the API identity.
 */
@RestController
@RequestMapping("/api/v1")
public class CatalogController {

  public record OwnerAbout(
      String ownerId, String login, String ownerType, String avatarUrl, String htmlUrl) {}

  public record RepositoryCard(
      String repositoryId,
      String ownerId,
      String name,
      String fullName,
      String description,
      String language,
      boolean archived,
      boolean fork,
      String activityStatus,
      Modules modules) {}

  /**
   * Rich repository About for detail pages. Numeric {@code id}/{@code owner.id} match the FE {@code
   * Repository} contract so ordinary dashboard reads can leave admin GET.
   */
  public record RepositoryAbout(
      long id,
      long githubId,
      String name,
      String fullName,
      String description,
      String visibility,
      String defaultBranch,
      String language,
      boolean fork,
      boolean archived,
      Integer stars,
      Integer watchers,
      Integer forks,
      Integer contributors,
      int openIssues,
      boolean trackingEnabled,
      boolean accessible,
      boolean trafficPermissionMissing,
      Instant githubCreatedAt,
      Instant githubUpdatedAt,
      Instant lastCommitAt,
      String githubUrl,
      String activityStatus,
      Instant lastActivityAt,
      List<String> topics,
      RepositoryHealthResponse health,
      OwnerDetail owner,
      Modules modules) {}

  public record OwnerDetail(
      long id, long githubId, String login, String ownerType, String avatarUrl, String htmlUrl) {}

  public record Modules(
      boolean dashboard,
      boolean traffic,
      boolean stats,
      boolean search,
      boolean topics,
      boolean growthEvents) {}

  public record RepositoryHealth(String repositoryId, Object health) {}

  private final CatalogResourceAccess access;
  private final OwnerDirectoryService owners;
  private final RepositoryService repositories;
  private final RepositoryHealthService health;
  private final ActivityClassifier activity;
  private final PublicationAccess publication;

  public CatalogController(
      CatalogResourceAccess access,
      OwnerDirectoryService owners,
      RepositoryService repositories,
      RepositoryHealthService health,
      ActivityClassifier activity,
      PublicationAccess publication) {
    this.access = access;
    this.owners = owners;
    this.repositories = repositories;
    this.health = health;
    this.activity = activity;
    this.publication = publication;
  }

  @GetMapping("/owners/{ownerId}")
  public OwnerAbout owner(@PathVariable String ownerId) {
    long id = parseId(ownerId, "ownerId");
    requireOwnerVisible(id);
    GitHubOwner owner = repositories.owner(id);
    return new OwnerAbout(
        Long.toString(owner.id()),
        owner.login(),
        owner.ownerType() == null ? null : owner.ownerType().name(),
        owner.avatarUrl(),
        owner.htmlUrl());
  }

  @GetMapping("/owners/{ownerId}/repositories")
  public CursorPage<RepositoryCard> ownerRepositories(
      @PathVariable String ownerId,
      @RequestParam(required = false) String name,
      @RequestParam(required = false) String cursor,
      @RequestParam(defaultValue = "20") int limit) {
    long id = parseId(ownerId, "ownerId");
    requireOwnerVisible(id);
    int pageSize = Math.min(Math.max(limit, 1), 100);
    String exactName = name == null || name.isBlank() ? null : name.trim();
    List<Repository> listed =
        repositories.list(false).stream().filter(repo -> repo.ownerId() == id).toList();
    List<Long> readable =
        access.filterReadable(
            listed.stream().map(Repository::id).toList(), PublicationAccess.Module.DASHBOARD);
    List<RepositoryCard> cards = new ArrayList<>();
    for (Repository repository : listed) {
      if (!readable.contains(repository.id())) {
        continue;
      }
      if (exactName != null && !repository.name().equalsIgnoreCase(exactName)) {
        continue;
      }
      cards.add(toCard(repository));
    }
    return page(cards, cursor, pageSize);
  }

  @GetMapping("/repositories/{repositoryId}")
  public RepositoryAbout repository(@PathVariable String repositoryId) {
    long id = parseId(repositoryId, "repositoryId");
    access.requireReadable(id, PublicationAccess.Module.DASHBOARD);
    Repository repository = repositories.get(id);
    RepositorySignals signals =
        access.canSeeCollectionStatus(repository.ownerId())
            ? repositories.signalsFor(List.of(id)).get(id)
            : null;
    return toAbout(repository, signals);
  }

  @GetMapping("/repositories/{repositoryId}/health")
  public RepositoryHealth repositoryHealth(@PathVariable String repositoryId) {
    long id = parseId(repositoryId, "repositoryId");
    access.requireReadable(id, PublicationAccess.Module.DASHBOARD);
    return new RepositoryHealth(Long.toString(id), health.forRepository(repositories.get(id)));
  }

  private void requireOwnerVisible(long ownerId) {
    List<OwnerDirectoryService.OwnerRow> rows = owners.list(null);
    OwnerDirectoryService.OwnerRow match =
        rows.stream().filter(row -> row.ownerId() == ownerId).findFirst().orElse(null);
    if (match == null) {
      throw ApiException.notFound("Owner not found");
    }
    List<Long> readable =
        access.filterReadable(match.repositoryIds(), PublicationAccess.Module.DASHBOARD);
    if (readable.isEmpty()) {
      throw ApiException.notFound("Owner not found");
    }
  }

  private RepositoryAbout toAbout(Repository repository, RepositorySignals signals) {
    GitHubOwner owner = repositories.owner(repository.ownerId());
    boolean accessible = signals == null || signals.accessible();
    boolean trafficPermissionMissing = signals != null && signals.trafficPermissionMissing();
    boolean statsReadable =
        access.canSeePrivateRepositories()
            || publication.allows(repository.id(), PublicationAccess.Module.STATS);
    String activityStatus =
        activity.classify(repository.archived(), repository.activityAt()).name();
    OwnerDetail ownerDetail =
        new OwnerDetail(
            owner.id(),
            owner.githubId(),
            owner.login(),
            owner.ownerType() == null ? null : owner.ownerType().name(),
            owner.avatarUrl(),
            owner.htmlUrl());
    return new RepositoryAbout(
        repository.id(),
        repository.githubId(),
        repository.name(),
        repository.fullName(),
        repository.description(),
        repository.visibility(),
        repository.defaultBranch(),
        repository.language(),
        repository.fork(),
        repository.archived(),
        statsReadable ? repository.stars() : null,
        statsReadable ? repository.watchers() : null,
        statsReadable ? repository.forks() : null,
        statsReadable ? repository.contributors() : null,
        repository.openIssues(),
        repository.trackingEnabled(),
        accessible,
        trafficPermissionMissing,
        repository.githubCreatedAt(),
        repository.githubUpdatedAt(),
        repository.lastCommitAt(),
        "https://github.com/" + repository.fullName(),
        activityStatus,
        repository.activityAt(),
        repositories.topics(repository.id()),
        health.forRepository(repository),
        ownerDetail,
        modulesFor(repository.id()));
  }

  private RepositoryCard toCard(Repository repository) {
    return new RepositoryCard(
        Long.toString(repository.id()),
        Long.toString(repository.ownerId()),
        repository.name(),
        repository.fullName(),
        repository.description(),
        repository.language(),
        repository.archived(),
        repository.fork(),
        activity.classify(repository.archived(), repository.activityAt()).name(),
        modulesFor(repository.id()));
  }

  private Modules modulesFor(long repositoryId) {
    return new Modules(
        publication.allows(repositoryId, PublicationAccess.Module.DASHBOARD),
        publication.allows(repositoryId, PublicationAccess.Module.TRAFFIC),
        publication.allows(repositoryId, PublicationAccess.Module.STATS),
        publication.allows(repositoryId, PublicationAccess.Module.SEARCH),
        publication.allows(repositoryId, PublicationAccess.Module.TOPICS),
        publication.allows(repositoryId, PublicationAccess.Module.GROWTH_EVENTS));
  }

  private static CursorPage<RepositoryCard> page(
      List<RepositoryCard> cards, String cursor, int pageSize) {
    long after = parseCursor(cursor);
    List<RepositoryCard> pageItems = new ArrayList<>();
    String next = null;
    for (RepositoryCard card : cards) {
      long id = Long.parseLong(card.repositoryId());
      if (id <= after) {
        continue;
      }
      if (pageItems.size() == pageSize) {
        next = card.repositoryId();
        break;
      }
      pageItems.add(card);
    }
    return CursorPage.of(pageItems, next);
  }

  private static long parseId(String raw, String field) {
    try {
      long value = Long.parseLong(raw.trim());
      if (value <= 0) {
        throw ApiException.validation("Invalid " + field);
      }
      return value;
    } catch (NumberFormatException ex) {
      throw ApiException.validation("Invalid " + field);
    }
  }

  private static long parseCursor(String cursor) {
    if (cursor == null || cursor.isBlank()) {
      return 0L;
    }
    try {
      long value = Long.parseLong(cursor.trim());
      if (value < 0) {
        throw ApiException.validation("Invalid cursor");
      }
      return value;
    } catch (NumberFormatException ex) {
      throw ApiException.validation("Invalid cursor");
    }
  }
}
