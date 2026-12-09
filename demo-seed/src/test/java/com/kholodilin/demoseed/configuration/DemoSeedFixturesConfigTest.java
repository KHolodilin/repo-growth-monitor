package com.kholodilin.demoseed.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DemoSeedFixturesConfigTest {

  @Test
  void fixturesDirReadsPackagedYaml() {
    assertThat(DemoSeedFixturesConfig.fixturesDir()).isEqualTo("fixtures/demo/");
  }

  @Test
  void normalizeDirAddsTrailingSlash() {
    assertThat(DemoSeedFixturesConfig.normalizeDir("fixtures/demo")).isEqualTo("fixtures/demo/");
  }

  @Test
  void normalizeDirRejectsBlank() {
    assertThatThrownBy(() -> DemoSeedFixturesConfig.normalizeDir(" "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void missingResourceFallsBackToDefault(@TempDir Path temp) throws Exception {
    try (URLClassLoader loader = new URLClassLoader(new URL[] {temp.toUri().toURL()}, null)) {
      ClassLoader previous = Thread.currentThread().getContextClassLoader();
      Thread.currentThread().setContextClassLoader(loader);
      try {
        assertThat(DemoSeedFixturesConfig.fixturesDir("missing-demo-seed.yml"))
            .isEqualTo(DemoSeedFixturesConfig.DEFAULT_FIXTURES_DIR);
      } finally {
        Thread.currentThread().setContextClassLoader(previous);
      }
    }
  }

  @Test
  void yamlWithoutSectionFallsBack(@TempDir Path temp) throws Exception {
    Path yaml = temp.resolve("demo-seed.yml");
    Files.writeString(yaml, "other: true\n", StandardCharsets.UTF_8);
    try (URLClassLoader loader = new URLClassLoader(new URL[] {temp.toUri().toURL()}, null)) {
      ClassLoader previous = Thread.currentThread().getContextClassLoader();
      Thread.currentThread().setContextClassLoader(loader);
      try {
        assertThat(DemoSeedFixturesConfig.fixturesDir("demo-seed.yml"))
            .isEqualTo(DemoSeedFixturesConfig.DEFAULT_FIXTURES_DIR);
      } finally {
        Thread.currentThread().setContextClassLoader(previous);
      }
    }
  }

  @Test
  void yamlFixturesDirIsNormalized(@TempDir Path temp) throws Exception {
    Path yaml = temp.resolve("demo-seed.yml");
    Files.writeString(
        yaml,
        """
        demo-seed:
          fixtures-dir: custom/fixtures
        """,
        StandardCharsets.UTF_8);
    try (URLClassLoader loader = new URLClassLoader(new URL[] {temp.toUri().toURL()}, null)) {
      ClassLoader previous = Thread.currentThread().getContextClassLoader();
      Thread.currentThread().setContextClassLoader(loader);
      try {
        assertThat(DemoSeedFixturesConfig.fixturesDir("demo-seed.yml"))
            .isEqualTo("custom/fixtures/");
      } finally {
        Thread.currentThread().setContextClassLoader(previous);
      }
    }
  }

  @Test
  void nonMapYamlFallsBack(@TempDir Path temp) throws Exception {
    Path yaml = temp.resolve("demo-seed.yml");
    Files.writeString(yaml, "just-a-string\n", StandardCharsets.UTF_8);
    try (URLClassLoader loader = new URLClassLoader(new URL[] {temp.toUri().toURL()}, null)) {
      ClassLoader previous = Thread.currentThread().getContextClassLoader();
      Thread.currentThread().setContextClassLoader(loader);
      try {
        assertThat(DemoSeedFixturesConfig.fixturesDir("demo-seed.yml"))
            .isEqualTo(DemoSeedFixturesConfig.DEFAULT_FIXTURES_DIR);
      } finally {
        Thread.currentThread().setContextClassLoader(previous);
      }
    }
  }

  @Test
  void missingFixturesDirKeyFallsBack(@TempDir Path temp) throws Exception {
    Path yaml = temp.resolve("demo-seed.yml");
    Files.writeString(
        yaml,
        """
        demo-seed:
          other: 1
        """,
        StandardCharsets.UTF_8);
    try (URLClassLoader loader = new URLClassLoader(new URL[] {temp.toUri().toURL()}, null)) {
      ClassLoader previous = Thread.currentThread().getContextClassLoader();
      Thread.currentThread().setContextClassLoader(loader);
      try {
        assertThat(DemoSeedFixturesConfig.fixturesDir("demo-seed.yml"))
            .isEqualTo(DemoSeedFixturesConfig.DEFAULT_FIXTURES_DIR);
      } finally {
        Thread.currentThread().setContextClassLoader(previous);
      }
    }
  }

  @Test
  void nullContextClassLoaderUsesConfigClassLoader() {
    ClassLoader previous = Thread.currentThread().getContextClassLoader();
    Thread.currentThread().setContextClassLoader(null);
    try {
      assertThat(DemoSeedFixturesConfig.fixturesDir()).isEqualTo("fixtures/demo/");
    } finally {
      Thread.currentThread().setContextClassLoader(previous);
    }
  }

  @Test
  void normalizeDirRejectsNull() {
    assertThatThrownBy(() -> DemoSeedFixturesConfig.normalizeDir(null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
