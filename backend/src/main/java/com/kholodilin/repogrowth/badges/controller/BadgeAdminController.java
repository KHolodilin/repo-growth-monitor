package com.kholodilin.repogrowth.badges.controller;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.service.BadgeClickStatsService;
import com.kholodilin.repogrowth.badges.service.BadgeConfigFactory;
import com.kholodilin.repogrowth.badges.service.BadgeConfigValidator;
import com.kholodilin.repogrowth.badges.service.BadgeManagementService;
import com.kholodilin.repogrowth.badges.service.BadgePreviewService;
import com.kholodilin.repogrowth.badges.service.BadgePublicationService;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.page.CursorPage;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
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
  private final BadgePreviewService previews;
  private final BadgePublicationService publication;
  private final BadgeClickStatsService clicks;
  private final EmbedCodeExporter embeds;
  private final BadgeConfigFactory configs;
  private final BadgeConfigValidator validator;
  private final RepositoryService repositories;
  private final OwnerAccessPolicy ownerAccess;

  public BadgeAdminController(
      BadgeManagementService management,
      BadgePreviewService previews,
      BadgePublicationService publication,
      BadgeClickStatsService clicks,
      EmbedCodeExporter embeds,
      BadgeConfigFactory configs,
      BadgeConfigValidator validator,
      RepositoryService repositories,
      OwnerAccessPolicy ownerAccess) {
    this.management = management;
    this.previews = previews;
    this.publication = publication;
    this.clicks = clicks;
    this.embeds = embeds;
    this.configs = configs;
    this.validator = validator;
    this.repositories = repositories;
    this.ownerAccess = ownerAccess;
  }

  @GetMapping("/owners/{ownerId}/badges")
  public CursorPage<BadgeResponse> list(
      @PathVariable long ownerId, Authentication authentication) {
    ownerAccess.requireAdmin(authentication, ownerId);
    repositories.owner(ownerId);
    return CursorPage.of(management.list(ownerId).stream().map(this::toResponse).toList(), null);
  }

  @PostMapping("/owners/{ownerId}/badges")
  public ResponseEntity<BadgeResponse> create(
      @PathVariable long ownerId,
      @RequestBody BadgeUpsertRequest request,
      Authentication auth,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
    ownerAccess.requireAdmin(auth, ownerId);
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
            config,
            request.name());
    return ResponseEntity.created(URI.create("/api/v1/admin/badges/" + created.id()))
        .body(toResponse(created));
  }

  @GetMapping("/badges/{badgeId}")
  public BadgeResponse get(@PathVariable long badgeId, Authentication authentication) {
    BadgeRecord badge = management.get(badgeId);
    ownerAccess.requireAdmin(authentication, badge.ownerId());
    return toResponse(badge);
  }

  @PutMapping("/badges/{badgeId}")
  public BadgeResponse update(
      @PathVariable long badgeId,
      @RequestBody BadgeUpsertRequest request,
      Authentication authentication) {
    BadgeRecord existing = management.get(badgeId);
    ownerAccess.requireAdmin(authentication, existing.ownerId());
    BadgeTheme theme = validator.requireTheme(request.theme());
    Period period = validator.requirePeriod(request.period());
    BadgeConfig config = buildConfig(existing.badgeType(), request);
    long version = request.version() == null ? existing.version() : request.version();
    return toResponse(
        management.update(
            badgeId, version, theme, period, request.repositoryId(), config, request.name()));
  }

  @PostMapping(
      value = "/owners/{ownerId}/badge-previews",
      produces = MediaType.APPLICATION_JSON_VALUE)
  public PreviewResponse preview(
      @PathVariable long ownerId,
      @RequestBody BadgeUpsertRequest request,
      Authentication authentication) {
    ownerAccess.requireAdmin(authentication, ownerId);
    BadgeType type = validator.requireType(request.type());
    BadgeTheme theme = validator.requireTheme(request.theme());
    Period period = validator.requirePeriod(request.period());
    BadgeConfig config = buildConfig(type, request);
    boolean publicProjection = request.publicProjection() == null || request.publicProjection();
    var result =
        previews.preview(
            ownerId, type, theme, period, request.repositoryId(), config, publicProjection);
    return new PreviewResponse(result.markup(), result.contentType(), result.publicProjection());
  }

  @GetMapping("/badges/{badgeId}/embed-code")
  public EmbedCodeResponse embedCode(
      @PathVariable long badgeId, Authentication authentication) {
    BadgeRecord badge = management.get(badgeId);
    ownerAccess.requireAdmin(authentication, badge.ownerId());
    return new EmbedCodeResponse(embeds.markdown(badge));
  }

  @PutMapping("/badges/{badgeId}/publication")
  public BadgeResponse publication(
      @PathVariable long badgeId,
      @RequestBody PublicationRequest request,
      Authentication authentication) {
    BadgeRecord existing = management.get(badgeId);
    ownerAccess.requireAdmin(authentication, existing.ownerId());
    if (request.published() == null) {
      throw ApiException.validation("published is required");
    }
    return toResponse(publication.setPublished(badgeId, request.published()));
  }

  @DeleteMapping("/badges/{badgeId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteBadge(@PathVariable long badgeId, Authentication authentication) {
    BadgeRecord existing = management.get(badgeId);
    ownerAccess.requireAdmin(authentication, existing.ownerId());
    publication.deleteBadge(badgeId);
  }

  @GetMapping("/badges/{badgeId}/clicks")
  public BadgeClickStatsService.ClickStats badgeClicks(
      @PathVariable long badgeId,
      @RequestParam(defaultValue = "30d") String period,
      Authentication authentication) {
    BadgeRecord badge = management.get(badgeId);
    ownerAccess.requireAdmin(authentication, badge.ownerId());
    return clicks.badgeStats(badgeId, period);
  }

  private BadgeConfig buildConfig(BadgeType type, BadgeUpsertRequest request) {
    return configs.create(
        type,
        request.format(),
        request.metrics(),
        request.showChange(),
        request.showMiniCharts(),
        request.includeProfileViews(),
        request.showOwner(),
        request.portfolioMode(),
        request.topCount(),
        request.selectionMode(),
        request.rankBy(),
        request.repositoryIds(),
        request.showDescription(),
        request.showLanguage(),
        request.showPortfolioTotal(),
        request.showComparisonBars(),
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
        management.nameOf(badge),
        badge.published(),
        badge.version(),
        badge.loadCount(),
        badge.clickCount(),
        embeds.markdown(badge));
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
      Boolean showOwner,
      Boolean showPortfolioTotal,
      Boolean showComparisonBars,
      String name,
      String viewCounterLabel) {}

  public record PublicationRequest(Boolean published) {}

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
      String name,
      boolean published,
      long version,
      long loadCount,
      long clickCount,
      String embedCode) {}

  public record PreviewResponse(String svg, String contentType, boolean publicProjection) {}

  public record EmbedCodeResponse(String markdown) {}
}
