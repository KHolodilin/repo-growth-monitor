package com.kholodilin.demoseed.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;

@SpringBootTest(classes = DemoSeedPropertiesTest.PropsOnly.class)
class DemoSeedPropertiesTest {

  @Configuration
  @EnableConfigurationProperties(DemoSeedProperties.class)
  static class PropsOnly {}

  @Autowired private DemoSeedProperties properties;

  @Test
  void bindsDemoSeedFromApplicationYaml() {
    assertThat(properties.getBootstrapDir()).isEqualTo("fixtures/bootstrap/");
    assertThat(properties.normalizedBootstrapDir()).isEqualTo("fixtures/bootstrap");
    assertThat(properties.getFixturesDir()).isEqualTo("fixtures/demo/");
    assertThat(properties.normalizedFixturesDir()).isEqualTo("fixtures/demo");
    assertThat(properties.getPreset()).isEqualTo("ui");
    assertThat(properties.getSeed()).isEqualTo(1L);
    assertThat(properties.getHistoryDays()).isEqualTo(30);
    assertThat(properties.getSchemaWaitSeconds()).isEqualTo(180);
  }

  @Test
  void fieldDefaultsMatchPackagedYaml() {
    DemoSeedProperties defaults = new DemoSeedProperties();
    assertThat(defaults.normalizedBootstrapDir()).isEqualTo("fixtures/bootstrap");
    assertThat(defaults.normalizedFixturesDir()).isEqualTo("fixtures/demo");
    assertThat(defaults.getPreset()).isEqualTo("ui");
    assertThat(defaults.getSeed()).isEqualTo(1L);
  }

  @Test
  void normalizedDirsUseCleanPath() {
    DemoSeedProperties props = new DemoSeedProperties();
    props.setBootstrapDir("custom/bootstrap/");
    props.setFixturesDir("custom/fixtures/");
    assertThat(props.normalizedBootstrapDir()).isEqualTo("custom/bootstrap");
    assertThat(props.normalizedFixturesDir()).isEqualTo("custom/fixtures");
  }

  @Test
  void normalizedDirsRejectBlank() {
    DemoSeedProperties props = new DemoSeedProperties();
    props.setFixturesDir("  ");
    assertThatThrownBy(props::normalizedFixturesDir)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("demo-seed.fixtures-dir");
    props.setFixturesDir("fixtures/demo/");
    props.setBootstrapDir("  ");
    assertThatThrownBy(props::normalizedBootstrapDir)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("demo-seed.bootstrap-dir");
  }

  @Test
  void toSettingsCopiesDemoParams() {
    DemoSeedProperties props = new DemoSeedProperties();
    props.setPreset("generated");
    props.setSeed(9L);
    props.setUserCount(3);
    props.setOwnerCount(4);
    props.setRepositoryCount(11);
    props.setHistoryDays(5);
    props.setBaseDate(LocalDate.of(2026, 3, 9));
    props.setSchemaWaitSeconds(12);

    assertThat(props.getUserCount()).isEqualTo(3);
    assertThat(props.getOwnerCount()).isEqualTo(4);
    assertThat(props.getRepositoryCount()).isEqualTo(11);
    assertThat(props.getBaseDate()).isEqualTo(LocalDate.of(2026, 3, 9));
    assertThat(props.getBootstrapDir()).isEqualTo("fixtures/bootstrap/");
    assertThat(props.getFixturesDir()).isEqualTo("fixtures/demo/");
    assertThat(props.getHistoryDays()).isEqualTo(5);
    assertThat(props.getSchemaWaitSeconds()).isEqualTo(12);
    assertThat(props.getPreset()).isEqualTo("generated");
    assertThat(props.getSeed()).isEqualTo(9L);

    DemoSeedSettings settings = props.toSettings();
    assertThat(settings.preset()).isEqualTo("generated");
    assertThat(settings.seed()).isEqualTo(9L);
    assertThat(settings.userCount()).isEqualTo(3);
    assertThat(settings.ownerCount()).isEqualTo(4);
    assertThat(settings.repositoryCount()).isEqualTo(11);
    assertThat(settings.historyDays()).isEqualTo(5);
    assertThat(settings.baseDate()).isEqualTo(LocalDate.of(2026, 3, 9));
    assertThat(settings.schemaWaitSeconds()).isEqualTo(12);
  }

  @Test
  void toSettingsDefaultsBaseDateWhenUnset() {
    DemoSeedProperties props = new DemoSeedProperties();
    props.setBaseDate(null);
    assertThat(props.toSettings().baseDate()).isNotNull();
  }
}
