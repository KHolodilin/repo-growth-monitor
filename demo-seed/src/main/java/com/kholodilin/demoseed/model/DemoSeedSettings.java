package com.kholodilin.demoseed.model;

import java.time.LocalDate;
import java.util.Objects;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.Accessors;

/** Immutable demo seed parameters (no JDBC — DataSource comes from {@code spring.datasource.*}). */
@Getter
@Accessors(fluent = true)
@Builder
@ToString(onlyExplicitlyIncluded = true)
@EqualsAndHashCode
public final class DemoSeedSettings {

  private final String preset;
  private final long seed;
  private final Integer userCount;
  private final Integer ownerCount;
  private final Integer repositoryCount;
  private final int historyDays;
  private final LocalDate baseDate;
  private final int schemaWaitSeconds;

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

  /** Log view: omit null Integer counts so logs never show the literal {@code null}. */
  @ToString.Include(name = "params", rank = 0)
  private String params() {
    StringBuilder text = new StringBuilder();
    text.append("preset=").append(preset);
    text.append(" seed=").append(seed);
    appendCount(text, "users", userCount);
    appendCount(text, "owners", ownerCount);
    appendCount(text, "repos", repositoryCount);
    text.append(" historyDays=").append(historyDays);
    text.append(" baseDate=").append(baseDate);
    text.append(" schemaWaitSeconds=").append(schemaWaitSeconds);
    return text.toString();
  }

  private static void appendCount(StringBuilder text, String label, Integer value) {
    if (value != null) {
      text.append(' ').append(label).append('=').append(value);
    }
  }
}
