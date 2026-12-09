package com.kholodilin.demoseed.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(classes = DemoSeedConfiguration.class)
class DemoSeedPropertiesTest {

  @Autowired private DemoSeedProperties properties;

  @Test
  void bindsFixturesDirFromApplicationYaml() {
    assertThat(properties.getFixturesDir()).isEqualTo("fixtures/demo/");
    assertThat(properties.normalizedFixturesDir()).isEqualTo("fixtures/demo/");
  }

  @Test
  void fieldDefaultMatchesPackagedYaml() {
    assertThat(new DemoSeedProperties().normalizedFixturesDir()).isEqualTo("fixtures/demo/");
  }

  @Test
  void normalizedFixturesDirAddsTrailingSlash() {
    DemoSeedProperties props = new DemoSeedProperties();
    props.setFixturesDir("custom/fixtures");
    assertThat(props.normalizedFixturesDir()).isEqualTo("custom/fixtures/");
  }

  @Test
  void normalizedFixturesDirRejectsBlank() {
    DemoSeedProperties props = new DemoSeedProperties();
    props.setFixturesDir("  ");
    assertThatThrownBy(props::normalizedFixturesDir)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("demo-seed.fixtures-dir");
  }

  @Test
  void normalizedFixturesDirRejectsNull() {
    DemoSeedProperties props = new DemoSeedProperties();
    props.setFixturesDir(null);
    assertThatThrownBy(props::normalizedFixturesDir)
        .isInstanceOf(IllegalArgumentException.class);
  }
}
