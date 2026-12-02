package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BadgeFooterTextsTest {
  @Test
  void joinsPeriodAndDateWhenBothPresent() {
    assertThat(BadgeFooterTexts.left("All time", "Dec 2, 2026"))
        .isEqualTo("All time · Dec 2, 2026");
    assertThat(BadgeFooterTexts.left("  Last 7 days ", " Dec 1 ")).isEqualTo("Last 7 days · Dec 1");
  }

  @Test
  void returnsSingleSideWhenOtherBlank() {
    assertThat(BadgeFooterTexts.left("All time", null)).isEqualTo("All time");
    assertThat(BadgeFooterTexts.left("", "Dec 2, 2026")).isEqualTo("Dec 2, 2026");
    assertThat(BadgeFooterTexts.left(null, "  ")).isEmpty();
    assertThat(BadgeFooterTexts.left(null, null)).isEmpty();
  }
}
