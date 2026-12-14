package com.kholodilin.repogrowth.badges.configuration;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.kholodilin.repogrowth.badges.model.BadgeSvgCacheKey;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.CachedSvg;
import com.kholodilin.repogrowth.badges.model.LanguagesBadgeSettings;
import com.kholodilin.repogrowth.badges.util.BadgeConfigCodec;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableConfigurationProperties({BadgesProperties.class, BadgesLanguagesProperties.class})
public class BadgesConfiguration {

  @Bean
  BadgesSettings badgesSettings(BadgesProperties properties) {
    return properties.toSettings();
  }

  @Bean
  LanguagesBadgeSettings languagesBadgeSettings(BadgesLanguagesProperties properties) {
    return properties.toSettings();
  }

  @Bean
  BadgeConfigCodec badgeConfigCodec(JsonMapper jsonMapper) {
    return new BadgeConfigCodec(jsonMapper);
  }

  /**
   * SVG cache. Values are loaded via {@link LoadingCache#get(Object, java.util.function.Function)}
   * in the image service; the default loader is unused.
   */
  @Bean
  LoadingCache<BadgeSvgCacheKey, CachedSvg> badgeSvgCache(BadgesSettings settings) {
    return Caffeine.newBuilder()
        .expireAfterWrite(settings.cacheTtl())
        .maximumSize(10_000)
        .build(key -> {
          throw new IllegalStateException("SVG cache requires an explicit loader");
        });
  }

  /** Shared public-endpoint rate limit (per process). */
  @Bean
  Bucket badgesPublicRateLimit(BadgesSettings settings) {
    Bandwidth limit =
        Bandwidth.builder()
            .capacity(settings.rateLimitPerMinute())
            .refillGreedy(settings.rateLimitPerMinute(), Duration.ofMinutes(1))
            .build();
    return Bucket.builder().addLimit(limit).build();
  }

  /** Bumped when publication state changes so cache keys cannot serve revoked badges. */
  @Bean
  AtomicLong badgesPublicationRevision() {
    return new AtomicLong(1L);
  }
}
