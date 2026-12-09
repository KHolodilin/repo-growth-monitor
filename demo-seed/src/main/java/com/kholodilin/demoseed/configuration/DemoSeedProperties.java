package com.kholodilin.demoseed.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/** Bound from {@code demo-seed.*} (see {@code application.yml}). */
@ConfigurationProperties(prefix = "demo-seed")
public class DemoSeedProperties {

  /** Classpath directory of {@code *.sql} fixtures. */
  private String fixturesDir = "fixtures/demo/";

  public String getFixturesDir() {
    return fixturesDir;
  }

  public void setFixturesDir(String fixturesDir) {
    this.fixturesDir = fixturesDir;
  }

  /** Fixtures classpath directory with a trailing {@code /}. */
  public String normalizedFixturesDir() {
    if (!StringUtils.hasText(fixturesDir)) {
      throw new IllegalArgumentException("demo-seed.fixtures-dir required");
    }
    String trimmed = fixturesDir.trim();
    return trimmed.endsWith("/") ? trimmed : trimmed + "/";
  }
}
