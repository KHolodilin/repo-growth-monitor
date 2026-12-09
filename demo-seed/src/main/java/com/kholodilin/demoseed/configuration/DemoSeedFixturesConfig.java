package com.kholodilin.demoseed.configuration;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Objects;
import org.yaml.snakeyaml.Yaml;

/** Classpath {@code demo-seed.yml} settings (fixtures directory, etc.). */
public final class DemoSeedFixturesConfig {

  static final String RESOURCE = "demo-seed.yml";
  static final String DEFAULT_FIXTURES_DIR = "fixtures/demo/";

  private DemoSeedFixturesConfig() {}

  /** Fixtures classpath directory with a trailing {@code /}. */
  public static String fixturesDir() {
    return fixturesDir(RESOURCE);
  }

  static String fixturesDir(String resource) {
    ClassLoader loader = Thread.currentThread().getContextClassLoader();
    if (loader == null) {
      loader = DemoSeedFixturesConfig.class.getClassLoader();
    }
    try (InputStream in = loader.getResourceAsStream(resource)) {
      if (in == null) {
        return DEFAULT_FIXTURES_DIR;
      }
      Object loaded = new Yaml().load(in);
      if (!(loaded instanceof Map<?, ?> root)) {
        return DEFAULT_FIXTURES_DIR;
      }
      Object section = root.get("demo-seed");
      if (!(section instanceof Map<?, ?> demoSeed)) {
        return DEFAULT_FIXTURES_DIR;
      }
      Object dir = demoSeed.get("fixtures-dir");
      if (dir == null) {
        return DEFAULT_FIXTURES_DIR;
      }
      return normalizeDir(Objects.toString(dir, DEFAULT_FIXTURES_DIR));
    } catch (IOException ex) {
      throw new IllegalStateException("Could not read " + resource, ex);
    }
  }

  static String normalizeDir(String classpathDir) {
    if (classpathDir == null || classpathDir.isBlank()) {
      throw new IllegalArgumentException("fixtures-dir required");
    }
    String trimmed = classpathDir.trim();
    return trimmed.endsWith("/") ? trimmed : trimmed + "/";
  }
}
