package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeClickTracker;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.AppSettings;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.net.URI;
import org.springframework.stereotype.Service;

@Service
public class BadgeRedirectService {
  private final BadgeJdbcRepository badges;
  private final BadgeClickTracker clickTracker;
  private final AppSettings appSettings;
  private final BadgesSettings badgesSettings;
  private final Bucket rateLimit;
  private final BadgeRedirectDestination destinations;

  public BadgeRedirectService(
      BadgeJdbcRepository badges,
      RepositoryService repositories,
      BadgeClickTracker clickTracker,
      AppSettings appSettings,
      BadgesSettings badgesSettings,
      Bucket badgesPublicRateLimit) {
    this.badges = badges;
    this.clickTracker = clickTracker;
    this.appSettings = appSettings;
    this.badgesSettings = badgesSettings;
    this.rateLimit = badgesPublicRateLimit;
    this.destinations = new BadgeRedirectDestination(repositories);
  }

  public URI redirect(String publicId, boolean trackClick) {
    consumeRateLimit();
    BadgeRecord badge =
        badges
            .findByPublicId(publicId)
            .filter(BadgeRecord::published)
            .orElseThrow(() -> ApiException.notFound("Badge not found"));
    URI destination = destination(badge);
    if (trackClick) {
      try {
        clickTracker.track(badge.id());
      } catch (RuntimeException ignored) {
        // analytics failure must not block redirect
      }
    }
    return destination;
  }

  URI destination(BadgeRecord badge) {
    return destinations.resolve(badge, publicBase());
  }

  private String publicBase() {
    if (badgesSettings.baseUrlOverride() != null && !badgesSettings.baseUrlOverride().isBlank()) {
      return trimSlash(badgesSettings.baseUrlOverride());
    }
    String base = appSettings.baseUrl();
    if (base == null || base.isBlank()) {
      return "";
    }
    return trimSlash(base);
  }

  private void consumeRateLimit() {
    ConsumptionProbe probe = rateLimit.tryConsumeAndReturnRemaining(1);
    if (!probe.isConsumed()) {
      long seconds = Math.max(1L, probe.getNanosToWaitForRefill() / 1_000_000_000L);
      throw new BadgeRateLimitedException(seconds);
    }
  }

  private static String trimSlash(String value) {
    return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }
}
