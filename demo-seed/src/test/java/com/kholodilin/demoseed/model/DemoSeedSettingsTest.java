package com.kholodilin.demoseed.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class DemoSeedSettingsTest {

  @Test
  void uiFactoryDefaults() {
    LocalDate day = LocalDate.of(2026, 3, 9);
    DemoSeedSettings settings = DemoSeedSettings.ui(day);
    assertThat(settings.preset()).isEqualTo("ui");
    assertThat(settings.seed()).isEqualTo(1L);
    assertThat(settings.historyDays()).isEqualTo(30);
    assertThat(settings.baseDate()).isEqualTo(day);
    assertThat(settings.userCount()).isNull();
    assertThat(settings.schemaWaitSeconds()).isZero();
  }

  @Test
  void generatedFactoryKeepsCounts() {
    DemoSeedSettings settings =
        DemoSeedSettings.generated(9L, 3, 4, 11, 5, LocalDate.of(2026, 1, 1));
    assertThat(settings.preset()).isEqualTo("generated");
    assertThat(settings.seed()).isEqualTo(9L);
    assertThat(settings.userCount()).isEqualTo(3);
    assertThat(settings.ownerCount()).isEqualTo(4);
    assertThat(settings.repositoryCount()).isEqualTo(11);
    assertThat(settings.historyDays()).isEqualTo(5);
  }

  @Test
  void rejectsInvalidHistoryOrWait() {
    LocalDate day = LocalDate.of(2026, 3, 9);
    assertThatThrownBy(() -> DemoSeedSettings.forLoad("ui", 1L, null, null, null, 0, day))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new DemoSeedSettings("ui", 1L, null, null, null, 30, day, -1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void requiresNonNullCoreFields() {
    LocalDate day = LocalDate.of(2026, 3, 9);
    assertThatThrownBy(() -> new DemoSeedSettings(null, 1L, null, null, null, 30, day, 0))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new DemoSeedSettings("ui", 1L, null, null, null, 30, null, 0))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void toStringListsBoundSeedFields() {
    LocalDate day = LocalDate.of(2026, 6, 1);
    DemoSeedSettings settings = DemoSeedSettings.forLoad("generated", 42L, 5, 7, 11, 14, day);
    assertThat(settings.toString())
        .isEqualTo(
            "DemoSeedSettings[preset=generated, seed=42, userCount=5, ownerCount=7,"
                + " repositoryCount=11, historyDays=14, baseDate=2026-06-01, schemaWaitSeconds=0]");
  }
}
