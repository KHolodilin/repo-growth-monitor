package com.kholodilin.repogrowth.badges.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NumberFormatTest {
  @Test
  void formatsCompactAndExactValues() {
    assertThat(NumberFormat.format(42)).isEqualTo("42");
    assertThat(NumberFormat.format(1500)).isEqualTo("1,500");
    assertThat(NumberFormat.format(12_500)).isEqualTo("12.5k");
    assertThat(NumberFormat.format(2_500_000)).isEqualTo("2.5M");
    assertThat(NumberFormat.format(-42)).isEqualTo("-42");
    assertThat(NumberFormat.formatExact(1500)).isEqualTo("1,500");
    assertThat(NumberFormat.formatChange(12L)).isEqualTo("+12");
    assertThat(NumberFormat.formatChange(-3L)).isEqualTo("-3");
    assertThat(NumberFormat.formatChange(0L)).isEqualTo("0");
    assertThat(NumberFormat.formatChange(null)).isEmpty();
    assertThat(NumberFormat.formatPercentChange(12.4d)).isEqualTo("+12.4%");
    assertThat(NumberFormat.formatPercentChange(-4.2d)).isEqualTo("-4.2%");
    assertThat(NumberFormat.formatPercentChange(0.0d)).isEqualTo("0%");
    assertThat(NumberFormat.formatPercentChange(null)).isEmpty();
  }
}
