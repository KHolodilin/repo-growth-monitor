package com.kholodilin.repogrowth.badges.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class BadgesPropertiesTest {
  @Test
  void appliesDefaultsAndMapsSettings() {
    BadgesProperties properties = new BadgesProperties(null, null, null, null, null);
    var settings = properties.toSettings();
    assertThat(settings.rateLimitPerMinute()).isEqualTo(120);
    assertThat(settings.cacheTtl()).isEqualTo(Duration.ofMinutes(5));
    assertThat(settings.maxSvgBytes()).isEqualTo(256_000);
    assertThat(settings.analyticsRetentionDays()).isEqualTo(400);
  }

  @Test
  void coercesNonPositiveLimitsToDefaults() {
    BadgesSettings settings =
        new BadgesProperties("https://x", 0, Duration.ofMinutes(1), 0, 0).toSettings();
    assertThat(settings.baseUrlOverride()).isEqualTo("https://x");
    assertThat(settings.rateLimitPerMinute()).isEqualTo(120);
    assertThat(settings.cacheTtl()).isEqualTo(Duration.ofMinutes(1));
    assertThat(settings.maxSvgBytes()).isEqualTo(256_000);
    assertThat(settings.analyticsRetentionDays()).isEqualTo(400);
  }
}
