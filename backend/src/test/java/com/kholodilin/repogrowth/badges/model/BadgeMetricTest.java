package com.kholodilin.repogrowth.badges.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BadgeMetricTest {
  @Test
  void classifiesFamiliesAndParsesAliases() {
    assertThat(BadgeMetric.STARS.isStats()).isTrue();
    assertThat(BadgeMetric.VIEWS.isTraffic()).isTrue();
    assertThat(BadgeMetric.VIEWS.requiresTrafficPublication()).isTrue();
    assertThat(BadgeMetric.STARS.requiresTrafficPublication()).isFalse();
    assertThat(BadgeMetric.STARS_GAINED.isStats()).isTrue();
    assertThat(BadgeMetric.STARS_GAINED.requiresStatsPublication()).isTrue();
    assertThat(BadgeMetric.STARS_GAINED.requiresTrafficPublication()).isFalse();
    assertThat(BadgeMetric.parse("unique-contributors")).isEqualTo(BadgeMetric.UNIQUE_CONTRIBUTORS);
    assertThat(BadgeMetric.tryParse("nope")).isEmpty();
    assertThat(BadgeMetric.PROFILE_VIEWS.label()).isEqualTo("Profile views");
  }
}
