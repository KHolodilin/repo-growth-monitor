package com.kholodilin.demoseed.model;

import java.time.LocalDate;
import java.util.Objects;
import lombok.Builder;

/** Immutable demo seed parameters (no JDBC — DataSource comes from {@code spring.datasource.*}). */
@Builder
public record DemoSeedSettings(
    String preset,
    long seed,
    Integer userCount,
    Integer ownerCount,
    Integer repositoryCount,
    int historyDays,
    LocalDate baseDate,
    int schemaWaitSeconds) {

  public DemoSeedSettings {
    Objects.requireNonNull(preset, "preset");
    Objects.requireNonNull(baseDate, "baseDate");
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

  @Override
  public String toString() {
    return "preset="
        + preset
        + " seed="
        + seed
        + " users="
        + userCount
        + " owners="
        + ownerCount
        + " repos="
        + repositoryCount
        + " historyDays="
        + historyDays
        + " baseDate="
        + baseDate
        + " schemaWaitSeconds="
        + schemaWaitSeconds;
  }
}
