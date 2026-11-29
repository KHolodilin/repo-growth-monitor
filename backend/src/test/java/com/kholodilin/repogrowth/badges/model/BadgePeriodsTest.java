package com.kholodilin.repogrowth.badges.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.common.model.period.Period;
import org.junit.jupiter.api.Test;

class BadgePeriodsTest {
  @Test
  void acceptsSubsetAndDefaultsTo30d() {
    assertThat(BadgePeriods.tryParse(null)).contains(Period.D30);
    assertThat(BadgePeriods.parse("7d")).isEqualTo(Period.D7);
    assertThat(BadgePeriods.parse("90d")).isEqualTo(Period.D90);
    assertThat(BadgePeriods.parse("all")).isEqualTo(Period.ALL);
    assertThat(BadgePeriods.wire(Period.D30)).isEqualTo("30d");
    assertThat(BadgePeriods.tryParse("1d")).isEmpty();
    assertThatThrownBy(() -> BadgePeriods.parse("1y")).isInstanceOf(IllegalArgumentException.class);
  }
}
