package com.kholodilin.demoseed.configuration;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import java.time.LocalDate;
import java.time.ZoneOffset;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bound from {@code demo-seed.*} (see {@code application.yml}). */
@Data
@ConfigurationProperties(prefix = "demo-seed")
public class DemoSeedProperties {

  /**
   * Classpath directory of system DDL {@code *.sql} (scanned/executed before {@link
   * com.kholodilin.demoseed.repository.DemoSeedParameterInserter#insertConfig}).
   */
  private String bootstrapDir = "fixtures/bootstrap/";

  /**
   * Classpath directory of demo data {@code *.sql} (scanned/executed after {@link
   * com.kholodilin.demoseed.repository.DemoSeedParameterInserter#insertConfig}).
   */
  private String fixturesDir = "fixtures/demo/";

  private String preset = "ui";
  private long seed = 1L;
  private Integer userCount;
  private Integer ownerCount;
  private Integer repositoryCount;
  private int historyDays = 30;
  private LocalDate baseDate;
  private int schemaWaitSeconds = 180;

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
