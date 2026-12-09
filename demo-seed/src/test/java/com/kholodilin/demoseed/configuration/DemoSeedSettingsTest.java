package com.kholodilin.demoseed.configuration;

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
    assertThatThrownBy(
            () -> new DemoSeedSettings("jdbc:x", "u", "p", "ui", 1L, null, null, null, 30, day, -1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void requiresNonNullCoreFields() {
    LocalDate day = LocalDate.of(2026, 3, 9);
    assertThatThrownBy(
            () -> new DemoSeedSettings(null, "u", "p", "ui", 1L, null, null, null, 30, day, 0))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void fromEnvironmentUsesDefaultsWhenUnset() {
    DemoSeedSettings settings = DemoSeedSettings.fromEnvironment(key -> null);
    assertThat(settings.jdbcUrl()).isEqualTo("jdbc:postgresql://postgres:5432/repogrowth_mock");
    assertThat(settings.username()).isEqualTo("postgres");
    assertThat(settings.password()).isEqualTo("postgres");
    assertThat(settings.preset()).isEqualTo("ui");
    assertThat(settings.seed()).isEqualTo(1L);
    assertThat(settings.userCount()).isNull();
    assertThat(settings.historyDays()).isEqualTo(30);
    assertThat(settings.schemaWaitSeconds()).isEqualTo(180);
  }

  @Test
  void fromEnvironmentHonorsOverrides() {
    DemoSeedSettings settings =
        DemoSeedSettings.fromEnvironment(key ->
            switch (key) {
              case "DEMO_SEED_JDBC_URL" -> "jdbc:postgresql://db:5432/x";
              case "PGUSER" -> "rgm";
              case "PGPASSWORD" -> "secret";
              case "DEMO_PRESET" -> "generated";
              case "DEMO_SEED" -> "9";
              case "DEMO_USER_COUNT" -> "4";
              case "DEMO_OWNER_COUNT" -> "5";
              case "DEMO_REPOSITORY_COUNT" -> "17";
              case "DEMO_HISTORY_DAYS" -> "7";
              case "DEMO_BASE_DATE" -> "2026-03-09";
              case "DEMO_SCHEMA_WAIT_SECONDS" -> "30";
              default -> null;
            });
    assertThat(settings.jdbcUrl()).isEqualTo("jdbc:postgresql://db:5432/x");
    assertThat(settings.username()).isEqualTo("rgm");
    assertThat(settings.password()).isEqualTo("secret");
    assertThat(settings.preset()).isEqualTo("generated");
    assertThat(settings.seed()).isEqualTo(9L);
    assertThat(settings.userCount()).isEqualTo(4);
    assertThat(settings.ownerCount()).isEqualTo(5);
    assertThat(settings.repositoryCount()).isEqualTo(17);
    assertThat(settings.historyDays()).isEqualTo(7);
    assertThat(settings.baseDate()).isEqualTo(LocalDate.of(2026, 3, 9));
    assertThat(settings.schemaWaitSeconds()).isEqualTo(30);
  }

  @Test
  void fromEnvironmentBlankFallsBackAndBuildsJdbcFromParts() {
    DemoSeedSettings settings =
        DemoSeedSettings.fromEnvironment(key ->
            switch (key) {
              case "PGHOST" -> "pg";
              case "PGPORT" -> "6543";
              case "PGDATABASE" -> "demo";
              case "DEMO_USER_COUNT" -> "  ";
              case "PGUSER" -> "";
              default -> null;
            });
    assertThat(settings.jdbcUrl()).isEqualTo("jdbc:postgresql://pg:6543/demo");
    assertThat(settings.username()).isEqualTo("postgres");
    assertThat(settings.userCount()).isNull();
  }

  @Test
  void fromEnvironmentSystemGetenvDelegates() {
    assertThat(DemoSeedSettings.fromEnvironment()).isNotNull();
  }
}
