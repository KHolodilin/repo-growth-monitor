package com.kholodilin.repogrowth.badges.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class BadgesLanguagesPropertiesTest {
  @Test
  void defaultsStaleAfterToFortyEightHours() {
    assertThat(new BadgesLanguagesProperties(null).toSettings().staleAfter())
        .isEqualTo(Duration.ofHours(48));
  }

  @Test
  void acceptsPositiveOverride() {
    assertThat(new BadgesLanguagesProperties(Duration.ofHours(6)).toSettings().staleAfter())
        .isEqualTo(Duration.ofHours(6));
  }

  @Test
  void rejectsZeroAndNegativeOverrides() {
    assertThatThrownBy(() -> new BadgesLanguagesProperties(Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new BadgesLanguagesProperties(Duration.ofHours(-1)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
