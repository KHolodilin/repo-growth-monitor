package com.kholodilin.demoseed.configuration;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/** Bound from {@code demo-seed.*} (see {@code application.yml}). */
@ConfigurationProperties(prefix = "demo-seed")
public class DemoSeedProperties {

  /** Classpath directory of system DDL {@code *.sql} (applied before {@code insertConfig}). */
  private String bootstrapDir = "fixtures/bootstrap/";

  /** Classpath directory of demo data {@code *.sql} (applied after {@code insertConfig}). */
  private String fixturesDir = "fixtures/demo/";

  private String preset = "ui";
  private long seed = 1L;
  private Integer userCount;
  private Integer ownerCount;
  private Integer repositoryCount;
  private int historyDays = 30;
  private LocalDate baseDate;
  private int schemaWaitSeconds = 180;

  public String getBootstrapDir() {
    return bootstrapDir;
  }

  public void setBootstrapDir(String bootstrapDir) {
    this.bootstrapDir = bootstrapDir;
  }

  public String getFixturesDir() {
    return fixturesDir;
  }

  public void setFixturesDir(String fixturesDir) {
    this.fixturesDir = fixturesDir;
  }

  public String getPreset() {
    return preset;
  }

  public void setPreset(String preset) {
    this.preset = preset;
  }

  public long getSeed() {
    return seed;
  }

  public void setSeed(long seed) {
    this.seed = seed;
  }

  public Integer getUserCount() {
    return userCount;
  }

  public void setUserCount(Integer userCount) {
    this.userCount = userCount;
  }

  public Integer getOwnerCount() {
    return ownerCount;
  }

  public void setOwnerCount(Integer ownerCount) {
    this.ownerCount = ownerCount;
  }

  public Integer getRepositoryCount() {
    return repositoryCount;
  }

  public void setRepositoryCount(Integer repositoryCount) {
    this.repositoryCount = repositoryCount;
  }

  public int getHistoryDays() {
    return historyDays;
  }

  public void setHistoryDays(int historyDays) {
    this.historyDays = historyDays;
  }

  public LocalDate getBaseDate() {
    return baseDate;
  }

  public void setBaseDate(LocalDate baseDate) {
    this.baseDate = baseDate;
  }

  public int getSchemaWaitSeconds() {
    return schemaWaitSeconds;
  }

  public void setSchemaWaitSeconds(int schemaWaitSeconds) {
    this.schemaWaitSeconds = schemaWaitSeconds;
  }

  /** Bootstrap classpath directory via {@link Path#normalize} + {@link StringUtils#cleanPath}. */
  public String normalizedBootstrapDir() {
    if (!StringUtils.hasText(bootstrapDir)) {
      throw new IllegalArgumentException("demo-seed.bootstrap-dir required");
    }
    return StringUtils.cleanPath(Path.of(bootstrapDir.trim()).normalize().toString());
  }

  /** Fixtures classpath directory via {@link Path#normalize} + {@link StringUtils#cleanPath}. */
  public String normalizedFixturesDir() {
    if (!StringUtils.hasText(fixturesDir)) {
      throw new IllegalArgumentException("demo-seed.fixtures-dir required");
    }
    return StringUtils.cleanPath(Path.of(fixturesDir.trim()).normalize().toString());
  }

  /** Snapshot used by the seed service (demo params only). */
  public DemoSeedSettings toSettings() {
    LocalDate day = baseDate != null ? baseDate : LocalDate.now(ZoneOffset.UTC);
    return new DemoSeedSettings(
        preset, seed, userCount, ownerCount, repositoryCount, historyDays, day, schemaWaitSeconds);
  }
}
