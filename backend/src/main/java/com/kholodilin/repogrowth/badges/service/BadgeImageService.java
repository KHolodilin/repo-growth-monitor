package com.kholodilin.repogrowth.badges.service;

import com.github.benmanes.caffeine.cache.LoadingCache;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgeRateLimitedException;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeSvgCacheKey;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.CachedSvg;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.service.render.SvgBadgeRendererRegistry;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import io.github.bucket4j.ConsumptionProbe;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;

@Service
public class BadgeImageService {
  private final BadgePublicRenderDependencies deps;
  private final SvgBadgeRendererRegistry renderers;
  private final LoadingCache<BadgeSvgCacheKey, CachedSvg> badgeSvgCache;
  private final AtomicLong badgesPublicationRevision;
  private final BadgesSettings settings;

  public BadgeImageService(
      BadgePublicRenderDependencies deps,
      SvgBadgeRendererRegistry renderers,
      LoadingCache<BadgeSvgCacheKey, CachedSvg> badgeSvgCache,
      AtomicLong badgesPublicationRevision,
      BadgesSettings settings) {
    this.deps = deps;
    this.renderers = renderers;
    this.badgeSvgCache = badgeSvgCache;
    this.badgesPublicationRevision = badgesPublicationRevision;
    this.settings = settings;
  }

  public ImageResult image(
      String publicId, BadgeTheme themeOverride, Period periodOverride, boolean trackLoad) {
    consumeRateLimit();
    BadgeRecord badge =
        deps.badges()
            .findByPublicId(publicId)
            .filter(BadgeRecord::published)
            .orElseThrow(() -> ApiException.notFound("Badge not found"));
    BadgeTheme theme = themeOverride == null ? badge.theme() : themeOverride;
    Period period = periodOverride == null ? badge.period() : periodOverride;
    deps.validator().requireTheme(theme.name());
    deps.validator().requirePeriod(period.wire());
    BadgeSvgCacheKey key =
        new BadgeSvgCacheKey(
            badge.publicId(), theme, period, badge.version(), badgesPublicationRevision.get());
    CachedSvg cached = badgeSvgCache.get(key, ignored -> render(badge, theme, period));
    if (cached.svg().getBytes(StandardCharsets.UTF_8).length > settings.maxSvgBytes()) {
      throw ApiException.serviceUnavailable("Badge image exceeds size limit");
    }
    if (trackLoad) {
      try {
        deps.loadTracker().track(badge.id());
      } catch (RuntimeException ignored) {
        // analytics failure must not block image delivery
      }
    }
    return new ImageResult(cached.svg(), cached.etag());
  }

  public void invalidatePublicId(String publicId) {
    badgeSvgCache.asMap().keySet().removeIf(key -> key.publicId().equals(publicId));
  }

  private CachedSvg render(BadgeRecord badge, BadgeTheme theme, Period period) {
    BadgeConfig config = deps.codec().read(badge.badgeType(), badge.configJson());
    long profileViews =
        badge.badgeType() == com.kholodilin.repogrowth.badges.model.BadgeType.VIEW_COUNTER
                || badge.badgeType() == com.kholodilin.repogrowth.badges.model.BadgeType.PROFILE
            ? badge.loadCount()
            : 0L;
    BadgeMetricsSnapshot snapshot =
        deps.snapshots()
            .build(
                badge.badgeType(),
                config,
                theme,
                period,
                badge.ownerId(),
                badge.repositoryId(),
                profileViews,
                true);
    String svg = renderers.render(badge.badgeType(), deps.models().from(snapshot));
    return new CachedSvg(svg, etag(svg));
  }

  private void consumeRateLimit() {
    ConsumptionProbe probe = deps.badgesPublicRateLimit().tryConsumeAndReturnRemaining(1);
    if (!probe.isConsumed()) {
      long seconds = Math.max(1L, probe.getNanosToWaitForRefill() / 1_000_000_000L);
      throw new BadgeRateLimitedException(seconds);
    }
  }

  private static String etag(String svg) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(svg.getBytes(StandardCharsets.UTF_8));
      return "\"" + HexFormat.of().formatHex(digest, 0, 8) + "\"";
    } catch (NoSuchAlgorithmException ex) {
      return "\"" + Integer.toHexString(svg.hashCode()) + "\"";
    }
  }

  public record ImageResult(String svg, String etag) {}
}
