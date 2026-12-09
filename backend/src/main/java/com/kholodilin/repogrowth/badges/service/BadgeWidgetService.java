package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgeRateLimitedException;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.service.render.TopRepositoriesHtmlRenderer;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import io.github.bucket4j.ConsumptionProbe;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Service;

/** Serves the public HTML widget for Top repositories badges (iframe embed path). */
@Service
public class BadgeWidgetService {
  private final BadgePublicRenderDependencies deps;
  private final TopRepositoriesHtmlRenderer htmlRenderer;

  public BadgeWidgetService(
      BadgePublicRenderDependencies deps, TopRepositoriesHtmlRenderer htmlRenderer) {
    this.deps = deps;
    this.htmlRenderer = htmlRenderer;
  }

  public WidgetResult widget(
      String publicId, BadgeTheme themeOverride, Period periodOverride, boolean trackLoad) {
    consumeRateLimit();
    BadgeRecord badge =
        deps.badges()
            .findByPublicId(publicId)
            .filter(BadgeRecord::published)
            .orElseThrow(() -> ApiException.notFound("Badge not found"));
    if (badge.badgeType() != BadgeType.TOP_REPOSITORIES) {
      throw ApiException.notFound("HTML widget is only available for Top repositories badges");
    }
    BadgeTheme theme = themeOverride == null ? badge.theme() : themeOverride;
    Period period = periodOverride == null ? badge.period() : periodOverride;
    deps.validator().requireTheme(theme.name());
    deps.validator().requirePeriod(period.wire());
    BadgeConfig config = deps.codec().read(badge.badgeType(), badge.configJson());
    BadgeMetricsSnapshot snapshot =
        deps.snapshots()
            .build(
                badge.badgeType(),
                config,
                theme,
                period,
                badge.ownerId(),
                badge.repositoryId(),
                0L,
                true);
    if (!(deps.models().from(snapshot) instanceof TopRepositoriesModel top)) {
      throw ApiException.serviceUnavailable("Top repositories model unavailable");
    }
    String html = htmlRenderer.renderDocument(top);
    if (trackLoad) {
      try {
        deps.loadTracker().track(badge.id());
      } catch (RuntimeException ignored) {
        // analytics failure must not block widget delivery
      }
    }
    return new WidgetResult(html, etag(html));
  }

  private void consumeRateLimit() {
    ConsumptionProbe probe = deps.badgesPublicRateLimit().tryConsumeAndReturnRemaining(1);
    if (!probe.isConsumed()) {
      long seconds = Math.max(1L, probe.getNanosToWaitForRefill() / 1_000_000_000L);
      throw new BadgeRateLimitedException(seconds);
    }
  }

  private static String etag(String html) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(html.getBytes(StandardCharsets.UTF_8));
      return "\"" + HexFormat.of().formatHex(digest, 0, 8) + "\"";
    } catch (NoSuchAlgorithmException ex) {
      return "\"" + Integer.toHexString(html.hashCode()) + "\"";
    }
  }

  public record WidgetResult(String html, String etag) {}
}
