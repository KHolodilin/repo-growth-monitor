package com.kholodilin.repogrowth.badges.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.badges.model.BadgeSvgCacheKey;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BadgesConfigurationTest {
  @Test
  void wiresSettingsCacheRateLimitAndCodec() {
    BadgesConfiguration configuration = new BadgesConfiguration();
    BadgesSettings settings =
        configuration.badgesSettings(
            new BadgesProperties("https://example", 10, Duration.ofSeconds(30), 1000, 30));
    assertThat(settings.baseUrlOverride()).isEqualTo("https://example");
    assertThat(configuration.badgeConfigCodec(JsonMapper.builder().build())).isNotNull();
    assertThat(configuration.badgesPublicationRevision().get()).isEqualTo(1L);
    Bucket bucket = configuration.badgesPublicRateLimit(settings);
    assertThat(bucket.tryConsume(1)).isTrue();
    var cache = configuration.badgeSvgCache(settings);
    BadgeSvgCacheKey key = new BadgeSvgCacheKey("abc", BadgeTheme.LIGHT, Period.D30, 1L, 1L);
    assertThatThrownBy(() -> cache.get(key)).isInstanceOf(IllegalStateException.class);
  }
}
