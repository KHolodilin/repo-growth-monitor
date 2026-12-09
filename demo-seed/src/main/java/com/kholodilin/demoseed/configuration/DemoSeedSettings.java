package com.kholodilin.demoseed.configuration;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.function.Function;

/** Immutable seed parameters (env / IT). */
public record DemoSeedSettings(
    String jdbcUrl,
    String username,
    String password,
    String preset,
    long seed,
    Integer userCount,
    Integer ownerCount,
    Integer repositoryCount,
    int historyDays,
    LocalDate baseDate,
    int schemaWaitSeconds) {

  public DemoSeedSettings {
    Objects.requireNonNull(jdbcUrl, "jdbcUrl");
    Objects.requireNonNull(username, "username");
    Objects.requireNonNull(password, "password");
    Objects.requireNonNull(preset, "preset");
    Objects.requireNonNull(baseDate, "baseDate");
    if (historyDays < 1) {
      throw new IllegalArgumentException("historyDays must be >= 1");
    }
    if (schemaWaitSeconds < 0) {
      throw new IllegalArgumentException("schemaWaitSeconds must be >= 0");
    }
  }

  /** IT / in-process load (no JDBC wait). */
  public static DemoSeedSettings forLoad(
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate) {
    return new DemoSeedSettings(
        "jdbc:unused",
        "unused",
        "unused",
        preset,
        seed,
        userCount,
        ownerCount,
        repositoryCount,
        historyDays,
        baseDate,
        0);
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

  public static DemoSeedSettings fromEnvironment() {
    return fromEnvironment(System::getenv);
  }

  public static DemoSeedSettings fromEnvironment(Function<String, String> env) {
    String host = envOr(env, "PGHOST", "postgres");
    String port = envOr(env, "PGPORT", "5432");
    String database = envOr(env, "PGDATABASE", envOr(env, "POSTGRES_DB", "repogrowth_mock"));
    String jdbc =
        envOr(env, "DEMO_SEED_JDBC_URL", "jdbc:postgresql://" + host + ":" + port + "/" + database);
    String user = envOr(env, "PGUSER", envOr(env, "POSTGRES_USER", "postgres"));
    String password = envOr(env, "PGPASSWORD", envOr(env, "POSTGRES_PASSWORD", "postgres"));
    String preset = envOr(env, "DEMO_PRESET", "ui");
    long seed = Long.parseLong(envOr(env, "DEMO_SEED", "1"));
    Integer users = optionalInt(env, "DEMO_USER_COUNT");
    Integer owners = optionalInt(env, "DEMO_OWNER_COUNT");
    Integer repos = optionalInt(env, "DEMO_REPOSITORY_COUNT");
    int history = Integer.parseInt(envOr(env, "DEMO_HISTORY_DAYS", "30"));
    LocalDate base =
        LocalDate.parse(envOr(env, "DEMO_BASE_DATE", LocalDate.now(ZoneOffset.UTC).toString()));
    int wait = Integer.parseInt(envOr(env, "DEMO_SCHEMA_WAIT_SECONDS", "180"));
    return new DemoSeedSettings(
        jdbc, user, password, preset, seed, users, owners, repos, history, base, wait);
  }

  private static String envOr(Function<String, String> env, String key, String fallback) {
    String value = env.apply(key);
    return value == null || value.isBlank() ? fallback : value;
  }

  private static Integer optionalInt(Function<String, String> env, String key) {
    String value = env.apply(key);
    if (value == null || value.isBlank()) {
      return null;
    }
    return Integer.valueOf(value);
  }
}
