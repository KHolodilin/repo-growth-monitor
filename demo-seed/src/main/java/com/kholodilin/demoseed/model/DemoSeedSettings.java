package com.kholodilin.demoseed.model;

import java.time.LocalDate;
import java.util.Objects;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/** Demo seed parameters (no JDBC — DataSource comes from {@code spring.datasource.*}). */
@Data
@Accessors(fluent = true)
@Builder
@NoArgsConstructor
public final class DemoSeedSettings {

  private String preset;
  private long seed;
  private Integer userCount;
  private Integer ownerCount;
  private Integer repositoryCount;
  private int historyDays;
  private LocalDate baseDate;
  private int schemaWaitSeconds;

  public DemoSeedSettings(
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate,
      int schemaWaitSeconds) {
    this.preset = Objects.requireNonNull(preset, "preset");
    this.seed = seed;
    this.userCount = userCount;
    this.ownerCount = ownerCount;
    this.repositoryCount = repositoryCount;
    this.historyDays = historyDays;
    this.baseDate = Objects.requireNonNull(baseDate, "baseDate");
    this.schemaWaitSeconds = schemaWaitSeconds;
    if (historyDays < 1) {
      throw new IllegalArgumentException("historyDays must be >= 1");
    }
    if (schemaWaitSeconds < 0) {
      throw new IllegalArgumentException("schemaWaitSeconds must be >= 0");
    }
  }

  /** IT / in-process load (no schema wait). */
  public static DemoSeedSettings forLoad(
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate) {
    return DemoSeedSettings.builder()
        .preset(preset)
        .seed(seed)
        .userCount(userCount)
        .ownerCount(ownerCount)
        .repositoryCount(repositoryCount)
        .historyDays(historyDays)
        .baseDate(baseDate)
        .schemaWaitSeconds(0)
        .build();
  }

  public static DemoSeedSettings ui(LocalDate baseDate) {
    return forLoad("ui", 1L, null, null, null, 30, baseDate);
  }

  public static DemoSeedSettings generated(
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate) {
    return forLoad(
        "generated", seed, userCount, ownerCount, repositoryCount, historyDays, baseDate);
  }
}
