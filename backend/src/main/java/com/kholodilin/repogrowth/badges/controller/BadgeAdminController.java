package com.kholodilin.repogrowth.badges.controller;

import com.kholodilin.repogrowth.badges.model.BadgeKitBlock;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.BadgeKitConfig;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.service.BadgeClickStatsService;
import com.kholodilin.repogrowth.badges.service.BadgeConfigFactory;
import com.kholodilin.repogrowth.badges.service.BadgeConfigValidator;
import com.kholodilin.repogrowth.badges.service.BadgeKitService;
import com.kholodilin.repogrowth.badges.service.BadgeManagementService;
import com.kholodilin.repogrowth.badges.service.BadgePreviewService;
import com.kholodilin.repogrowth.badges.service.BadgePublicationService;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.page.CursorPage;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class BadgeAdminController {
  private final BadgeManagementService management;
  private final BadgeKitService kits;
  private final BadgePreviewService previews;
  private final BadgePublicationService publication;
  private final BadgeClickStatsService clicks;
  private final EmbedCodeExporter embeds;
  private final BadgeConfigFactory configs;
  private final BadgeConfigValidator validator;
  private final BadgeMetricsSnapshotService snapshots;
  private final RepositoryService repositories;

  public BadgeAdminController(
      BadgeManagementService management,
      BadgeKitService kits,
      BadgePreviewService previews,
      BadgePublicationService publication,
      BadgeClickStatsService clicks,
      EmbedCodeExporter embeds,
      BadgeConfigFactory configs,
      BadgeConfigValidator validator,
      BadgeMetricsSnapshotService snapshots,
      RepositoryService repositories) {
    this.management = management;
    this.kits = kits;
    this.previews = previews;
    this.publication = publication;
    this.clicks = clicks;
    this.embeds = embeds;
    this.configs = configs;
    this.validator = validator;
    this.snapshots = snapshots;
    this.repositories = repositories;
  }

  @GetMapping("/owners/{ownerId}/badges")
  public CursorPage<BadgeResponse> list(@PathVariable long ownerId) {
    repositories.owner(ownerId);
    return CursorPage.of(management.list(ownerId).stream().map(this::toResponse).toList(), null);
  }

  @PostMapping("/owners/{ownerId}/badges")
  public ResponseEntity<BadgeResponse> create(
      @PathVariable long ownerId,
      @RequestBody BadgeUpsertRequest request,
      Authentication auth,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
    BadgeType type = validator.requireType(request.type());
    BadgeTheme theme = validator.requireTheme(request.theme());
    Period period = validator.requirePeriod(request.period());
    BadgeConfig config = buildConfig(type, request);
    BadgeRecord created =
        management.create(
            ownerId,
            actorId(auth),
            idempotencyKey,
            type,
            theme,
            period,
            request.repositoryId(),
            config);
    return ResponseEntity.created(URI.create("/api/v1/admin/badges/" + created.id()))
        .body(toResponse(created));
  }

  @GetMapping("/badges/{badgeId}")
  public BadgeResponse get(@PathVariable long badgeId) {
    return toResponse(management.get(badgeId));
  }

  @PutMapping("/badges/{badgeId}")
  public BadgeResponse update(@PathVariable long badgeId, @RequestBody BadgeUpsertRequest request) {
    BadgeRecord existing = management.get(badgeId);
    BadgeTheme theme = validator.requireTheme(request.theme());
    Period period = validator.requirePeriod(request.period());
    BadgeConfig config = buildConfig(existing.badgeType(), request);
    long version = request.version() == null ? existing.version() : request.version();
    return toResponse(
        management.update(badgeId, version, theme, period, request.repositoryId(), config));
  }

  @PostMapping(
      value = "/owners/{ownerId}/badge-previews",
      produces = MediaType.APPLICATION_JSON_VALUE)
  public PreviewResponse preview(
      @PathVariable long ownerId, @RequestBody BadgeUpsertRequest request) {
    BadgeType type = validator.requireType(request.type());
    BadgeTheme theme = validator.requireTheme(request.theme());
    Period period = validator.requirePeriod(request.period());
    BadgeConfig config = buildConfig(type, request);
    boolean publicProjection = request.publicProjection() == null || request.publicProjection();
    var result =
        previews.preview(
            ownerId, type, theme, period, request.repositoryId(), config, publicProjection);
    return new PreviewResponse(result.svg(), "image/svg+xml", result.publicProjection());
  }

  @GetMapping("/badges/{badgeId}/embed-code")
  public EmbedCodeResponse embedCode(
      @PathVariable long badgeId, @RequestParam(defaultValue = "markdown") String layout) {
    BadgeRecord badge = management.get(badgeId);
    if ("text".equalsIgnoreCase(layout) && badge.badgeType() == BadgeType.TOP_REPOSITORIES) {
      BadgeConfig config = management.configOf(badge);
      BadgeMetricsSnapshot snapshot =
          snapshots.build(
              badge.badgeType(),
              config,
              badge.theme(),
              badge.period(),
              badge.ownerId(),
              badge.repositoryId(),
              badge.loadCount(),
              false);
      String ownerLogin = repositories.owner(badge.ownerId()).login();
      List<TopRepoItem> items = snapshot.topRepositories();
      return new EmbedCodeResponse(embeds.topRepositoriesTextLayout(badge, items, ownerLogin));
    }
    return new EmbedCodeResponse(embeds.markdown(badge));
  }

  @PutMapping("/badges/{badgeId}/publication")
  public BadgeResponse publication(
      @PathVariable long badgeId, @RequestBody PublicationRequest request) {
    if (request.published() == null) {
      throw ApiException.validation("published is required");
    }
    return toResponse(publication.setPublished(badgeId, request.published()));
  }

  @DeleteMapping("/badges/{badgeId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteBadge(@PathVariable long badgeId) {
    publication.deleteBadge(badgeId);
  }

  @GetMapping("/badges/{badgeId}/clicks")
  public BadgeClickStatsService.ClickStats badgeClicks(
      @PathVariable long badgeId, @RequestParam(defaultValue = "30d") String period) {
    return clicks.badgeStats(badgeId, period);
  }

  @PostMapping("/owners/{ownerId}/badge-kits")
  public ResponseEntity<KitResponse> createKit(
      @PathVariable long ownerId,
      @RequestBody KitUpsertRequest request,
      Authentication auth,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
    BadgeTheme theme = validator.requireTheme(request.theme());
    Period period = validator.requirePeriod(request.period());
    BadgeKitConfig config =
        new BadgeKitConfig(
            request.includeCompactProfile() == null || request.includeCompactProfile(),
            request.includeRepositoryTraffic() == null || request.includeRepositoryTraffic(),
            request.includePortfolioGrowth() == null || request.includePortfolioGrowth(),
            request.includeTopRepositories() == null || request.includeTopRepositories());
    BadgeKitRecord created =
        kits.create(
            ownerId,
            actorId(auth),
            idempotencyKey,
            theme,
            period,
            request.trafficRepositoryId(),
            config);
    return ResponseEntity.created(URI.create("/api/v1/admin/badge-kits/" + created.id()))
        .body(toKitResponse(created));
  }

  @GetMapping("/badge-kits/{kitId}")
  public KitResponse getKit(@PathVariable long kitId) {
    return toKitResponse(kits.get(kitId));
  }

  @PutMapping("/badge-kits/{kitId}")
  public KitResponse updateKit(@PathVariable long kitId, @RequestBody KitUpsertRequest request) {
    BadgeKitRecord existing = kits.get(kitId);
    BadgeTheme theme = validator.requireTheme(request.theme());
    Period period = validator.requirePeriod(request.period());
    BadgeKitConfig config =
        new BadgeKitConfig(
            request.includeCompactProfile() == null || request.includeCompactProfile(),
            request.includeRepositoryTraffic() == null || request.includeRepositoryTraffic(),
            request.includePortfolioGrowth() == null || request.includePortfolioGrowth(),
            request.includeTopRepositories() == null || request.includeTopRepositories());
    long version = request.version() == null ? existing.version() : request.version();
    List<BadgeKitBlock> blocks =
        request.blocks() == null
            ? null
            : request.blocks().stream()
                .map(b -> new BadgeKitBlock(kitId, b.badgeId(), b.sortOrder(), b.enabled()))
                .toList();
    BadgeKitRecord updated = kits.update(kitId, version, theme, period, config, blocks);
    if (request.published() != null) {
      publication.setKitPublished(kitId, request.published());
      updated = kits.get(kitId);
    }
    return toKitResponse(updated);
  }

  @GetMapping("/badge-kits/{kitId}/embed-code")
  public EmbedCodeResponse kitEmbed(@PathVariable long kitId) {
    BadgeKitRecord kit = kits.get(kitId);
    StringBuilder md = new StringBuilder();
    for (BadgeKitBlock block : kits.blocks(kitId)) {
      if (!block.enabled()) {
        continue;
      }
      BadgeRecord badge = management.get(block.badgeId());
      if (!badge.published()) {
        continue;
      }
      md.append(embeds.markdown(badge)).append("\n\n");
    }
    if (md.isEmpty()) {
      md.append("<!-- badge kit ")
          .append(kit.publicId())
          .append(" has no enabled published blocks -->\n");
    }
    return new EmbedCodeResponse(md.toString().trim());
  }

  @DeleteMapping("/badge-kits/{kitId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteKit(@PathVariable long kitId) {
    publication.deleteKit(kitId);
  }

  @GetMapping("/badge-kits/{kitId}/clicks")
  public BadgeClickStatsService.ClickStats kitClicks(
      @PathVariable long kitId, @RequestParam(defaultValue = "30d") String period) {
    return clicks.kitStats(kitId, period);
  }

  private BadgeConfig buildConfig(BadgeType type, BadgeUpsertRequest request) {
    return configs.create(
        type,
        request.format(),
        request.metrics(),
        request.showChange(),
        request.showMiniCharts(),
        request.includeProfileViews(),
        request.portfolioMode(),
        request.topCount(),
        request.selectionMode(),
        request.rankBy(),
        request.repositoryIds(),
        request.showDescription(),
        request.showLanguage(),
        request.excludeArchived(),
        request.excludeForks(),
        request.viewCounterLabel());
  }

  private BadgeResponse toResponse(BadgeRecord badge) {
    return new BadgeResponse(
        badge.id(),
        badge.publicId(),
        badge.ownerId(),
        badge.repositoryId(),
        badge.kitId(),
        badge.badgeType().name(),
        badge.theme().name(),
        badge.period().wire(),
        management.configOf(badge),
        badge.published(),
        badge.version(),
        badge.loadCount(),
        badge.clickCount(),
        embeds.markdown(badge));
  }

  private KitResponse toKitResponse(BadgeKitRecord kit) {
    return new KitResponse(
        kit.id(),
        kit.publicId(),
        kit.ownerId(),
        kit.theme().name(),
        kit.period().wire(),
        kits.configOf(kit),
        kit.published(),
        kit.version(),
        kits.blocks(kit.id()).stream()
            .map(b ->
                new KitBlockResponse(
                    b.badgeId(),
                    b.sortOrder(),
                    b.enabled(),
                    toResponse(management.get(b.badgeId()))))
            .toList());
  }

  private static long actorId(Authentication auth) {
    if (auth == null || !(auth.getPrincipal() instanceof AppUserPrincipal principal)) {
      throw ApiException.unauthorized("Authentication required");
    }
    return principal.userId();
  }

  public record BadgeUpsertRequest(
      String type,
      String theme,
      String period,
      Long repositoryId,
      Long version,
      Boolean publicProjection,
      String format,
      List<String> metrics,
      Boolean showChange,
      Boolean showMiniCharts,
      Boolean includeProfileViews,
      String portfolioMode,
      Integer topCount,
      String selectionMode,
      String rankBy,
      List<Long> repositoryIds,
      Boolean showDescription,
      Boolean showLanguage,
      Boolean excludeArchived,
      Boolean excludeForks,
      String viewCounterLabel) {}

  public record PublicationRequest(Boolean published) {}

  public record KitUpsertRequest(
      String theme,
      String period,
      Long version,
      Boolean published,
      Long trafficRepositoryId,
      Boolean includeCompactProfile,
      Boolean includeRepositoryTraffic,
      Boolean includePortfolioGrowth,
      Boolean includeTopRepositories,
      List<KitBlockUpdate> blocks) {}

  public record KitBlockUpdate(long badgeId, int sortOrder, boolean enabled) {}

  public record BadgeResponse(
      long id,
      String publicId,
      long ownerId,
      Long repositoryId,
      Long kitId,
      String type,
      String theme,
      String period,
      BadgeConfig config,
      boolean published,
      long version,
      long loadCount,
      long clickCount,
      String embedCode) {}

  public record KitResponse(
      long id,
      String publicId,
      long ownerId,
      String theme,
      String period,
      BadgeKitConfig config,
      boolean published,
      long version,
      List<KitBlockResponse> blocks) {}

  public record KitBlockResponse(
      long badgeId, int sortOrder, boolean enabled, BadgeResponse badge) {}

  public record PreviewResponse(String svg, String contentType, boolean publicProjection) {}

  public record EmbedCodeResponse(String markdown) {}
}
