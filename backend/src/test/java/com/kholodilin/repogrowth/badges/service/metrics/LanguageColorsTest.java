package com.kholodilin.repogrowth.badges.service.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LanguageColorsTest {
  @Test
  void knownUnknownAndBlankLanguages() {
    assertThat(LanguageColors.color("Java")).isEqualTo("#b07219");
    assertThat(LanguageColors.color("unknown-lang")).isEqualTo("#8b949e");
    assertThat(LanguageColors.color(null)).isEqualTo("#8b949e");
    assertThat(LanguageColors.color("  ")).isEqualTo("#8b949e");
  }
}
