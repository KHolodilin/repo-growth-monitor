package com.kholodilin.repogrowth.badges.service;

import com.github.benmanes.caffeine.cache.LoadingCache;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeSvgCacheKey;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.CachedSvg;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.render.SvgBadgeRendererRegistry;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeLoadTracker;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;

@Service
public class BadgeImageService {
  private final BadgeJdbcRepository badges;
  private final BadgeConfigCodec codec;
  private final BadgeConfigValidator validator;
  private final BadgeMetricsSnapshotService snapshots;
  private final BadgeRenderModelFactory models;
  private final SvgBadgeRendererRegistry renderers;
  private final BadgeLoadTracker loadTracker;
  private final LoadingCache<BadgeSvgCacheKey, CachedSvg> cache;
  private final Bucket rateLimit;
  private final AtomicLong publicationRevision;
  private final BadgesSettings settings;

  public BadgeImageService(
      BadgeJdbcRepository badges,
      BadgeConfigCodec codec,
      BadgeConfigValidator validator,
      BadgeMetricsSnapshotService snapshots,
      BadgeRenderModelFactory models,
      SvgBadgeRendererRegistry renderers,
      BadgeLoadTracker loadTracker,
      LoadingCache<BadgeSvgCacheKey, CachedSvg> badgeSvgCache,
      Bucket badgesPublicRateLimit,
      AtomicLong badgesPublicationRevision,
      BadgesSettings settings) {
    this.badges = badges;
    this.codec = codec;
    this.validator = validator;
    this.snapshots = snapshots;
    this.models = models;
    this.renderers = renderers;
    this.loadTracker = loadTracker;
    this.cache = badgeSvgCache;
    this.rateLimit = badgesPublicRateLimit;
    this.publicationRevision = badgesPublicationRevision;
    this.settings = settings;
  }

  public ImageResult image(
      String publicId, BadgeTheme themeOverride, Period periodOverride, boolean trackLoad) {
    consumeRateLimit();
    BadgeRecord badge =
        badges
            .findByPublicId(publicId)
            .filter(BadgeRecord::published)
            .orElseThrow(() -> ApiException.notFound("Badge not found"));
    BadgeTheme theme = themeOverride == null ? badge.theme() : themeOverride;
    Period period = periodOverride == null ? badge.period() : periodOverride;
    validator.requireTheme(theme.name());
    validator.requirePeriod(period.wire());
    BadgeSvgCacheKey key =
        new BadgeSvgCacheKey(
            badge.publicId(), theme, period, badge.version(), publicationRevision.get());
    CachedSvg cached = cache.get(key, ignored -> render(badge, theme, period));
    if (cached.svg().getBytes(StandardCharsets.UTF_8).length > settings.maxSvgBytes()) {
      throw ApiException.serviceUnavailable("Badge image exceeds size limit");
    }
    if (trackLoad) {
      try {
        loadTracker.track(badge.id());
      } catch (RuntimeException ignored) {
        // analytics failure must not block image delivery
      }
    }
    return new ImageResult(cached.svg(), cached.etag());
  }

  public void invalidatePublicId(String publicId) {
    cache.asMap().keySet().removeIf(key -> key.publicId().equals(publicId));
  }

  private CachedSvg render(BadgeRecord badge, BadgeTheme theme, Period period) {
    BadgeConfig config = codec.read(badge.badgeType(), badge.configJson());
    long profileViews =
        badge.badgeType() == com.kholodilin.repogrowth.badges.model.BadgeType.VIEW_COUNTER
                || badge.badgeType() == com.kholodilin.repogrowth.badges.model.BadgeType.PROFILE
            ? badge.loadCount()
            : 0L;
    BadgeMetricsSnapshot snapshot =
        snapshots.build(
            badge.badgeType(),
            config,
            theme,
            period,
            badge.ownerId(),
            badge.repositoryId(),
            profileViews,
            true);
    String svg = renderers.render(badge.badgeType(), models.from(snapshot));
    return new CachedSvg(svg, etag(svg));
  }

  private void consumeRateLimit() {
    ConsumptionProbe probe = rateLimit.tryConsumeAndReturnRemaining(1);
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
