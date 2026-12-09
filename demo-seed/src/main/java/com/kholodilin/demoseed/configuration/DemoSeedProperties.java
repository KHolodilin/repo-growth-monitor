package com.kholodilin.demoseed.configuration;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/** Bound from {@code demo-seed.*} (see {@code application.yml}). */
@Getter
@Setter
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
    return DemoSeedSettings.builder()
        .preset(preset)
        .seed(seed)
        .userCount(userCount)
        .ownerCount(ownerCount)
        .repositoryCount(repositoryCount)
        .historyDays(historyDays)
        .baseDate(day)
        .schemaWaitSeconds(schemaWaitSeconds)
        .build();
  }
}
