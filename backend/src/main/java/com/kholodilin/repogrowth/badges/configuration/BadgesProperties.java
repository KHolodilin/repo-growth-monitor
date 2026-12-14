package com.kholodilin.repogrowth.badges.configuration;

import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("badges")
public record BadgesProperties(
    String baseUrl,
    Integer rateLimitPerMinute,
    Duration cacheTtl,
    Integer maxSvgBytes,
    Integer analyticsRetentionDays) {

  public BadgesSettings toSettings() {
    return new BadgesSettings(
        baseUrl,
        positiveOrDefault(rateLimitPerMinute, 120),
        cacheTtl == null ? Duration.ofMinutes(5) : cacheTtl,
        positiveOrDefault(maxSvgBytes, 256_000),
        positiveOrDefault(analyticsRetentionDays, 400));
  }

  private static int positiveOrDefault(Integer value, int defaultValue) {
    if (value == null) {
      return defaultValue;
    }
    int unboxed = value;
    return unboxed <= 0 ? defaultValue : unboxed;
  }
}
