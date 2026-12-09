package com.kholodilin.repogrowth.support;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.core.io.ClassPathResource;

/**
 * Loads {@code classpath:fixtures/demo/*.sql} with the same file order as {@code
 * tools/demo-seed/run.sh}. Test-scoped — not packaged into the production JAR.
 *
 * <p>Uses a dollar-quote-aware splitter so {@code DO $$ … $$} blocks survive JDBC execution.
 */
public final class DemoSqlFixtureLoader {

  public static final String CLASSPATH_DIR = "fixtures/demo/";

  public static final List<String> ORDERED_FILES =
      List.of(
          "00-params.sql",
          "05-users.sql",
          "10-catalog.sql",
          "20-publication.sql",
          "30-traffic-stats.sql",
          "40-search-topics.sql",
          "50-events.sql");

  public record Params(
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate) {

    public Params {
      Objects.requireNonNull(preset, "preset");
      Objects.requireNonNull(baseDate, "baseDate");
      if (historyDays < 1) {
        throw new IllegalArgumentException("historyDays must be >= 1");
      }
    }

    public static Params ui(LocalDate baseDate) {
      return new Params("ui", 1L, null, null, null, 30, baseDate);
    }

    public static Params generated(
        long seed,
        Integer userCount,
        Integer ownerCount,
        Integer repositoryCount,
        int historyDays,
        LocalDate baseDate) {
      return new Params(
          "generated", seed, userCount, ownerCount, repositoryCount, historyDays, baseDate);
    }
  }

  private DemoSqlFixtureLoader() {}

  public static void load(Connection connection, Params params) throws SQLException {
    boolean previous = connection.getAutoCommit();
    connection.setAutoCommit(false);
    try {
      try (Statement st = connection.createStatement()) {
        st.execute("DROP TABLE IF EXISTS demo_seed_config");
        st.execute(
            """
            CREATE TABLE demo_seed_config (
              preset text NOT NULL,
              seed bigint NOT NULL,
              user_count int,
              owner_count int,
              repository_count int,
              history_days int NOT NULL,
              base_date date NOT NULL
            )
            """);
        st.execute(
            """
            INSERT INTO demo_seed_config (
              preset, seed, user_count, owner_count, repository_count, history_days, base_date
            ) VALUES (
              '%s', %d, %s, %s, %s, %d, DATE '%s'
            )
            """
                .formatted(
                    escapeLiteral(params.preset()),
                    params.seed(),
                    nullableInt(params.userCount()),
                    nullableInt(params.ownerCount()),
                    nullableInt(params.repositoryCount()),
                    params.historyDays(),
                    params.baseDate()));
      }
      for (String file : ORDERED_FILES) {
        executeScript(connection, readClasspath(CLASSPATH_DIR + file), file);
      }
      connection.commit();
    } catch (SQLException | RuntimeException ex) {
      connection.rollback();
      throw ex instanceof SQLException sqlEx ? sqlEx : new SQLException(ex);
    } finally {
      connection.setAutoCommit(previous);
    }
  }

  static void executeScript(Connection connection, String script, String label)
      throws SQLException {
    try (Statement st = connection.createStatement()) {
      for (String statement : splitStatements(script)) {
        if (!statement.isBlank()) {
          try {
            st.execute(statement);
          } catch (SQLException ex) {
            throw new SQLException("Failed in " + label + ": " + ex.getMessage(), ex);
          }
        }
      }
    }
  }

  /** Splits on {@code ;} outside quotes / dollar-quoted bodies / line comments. */
  public static List<String> splitStatements(String script) {
    List<String> out = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    int i = 0;
    int n = script.length();
    while (i < n) {
      char c = script.charAt(i);
      if (c == '-' && i + 1 < n && script.charAt(i + 1) == '-') {
        int end = script.indexOf('\n', i);
        if (end < 0) {
          break;
        }
        i = end + 1;
        continue;
      }
      if (c == '/' && i + 1 < n && script.charAt(i + 1) == '*') {
        int end = script.indexOf("*/", i + 2);
        if (end < 0) {
          throw new IllegalArgumentException("Unclosed block comment");
        }
        i = end + 2;
        continue;
      }
      if (c == '\'') {
        current.append(c);
        i++;
        while (i < n) {
          char q = script.charAt(i);
          current.append(q);
          i++;
          if (q == '\'' && i < n && script.charAt(i) == '\'') {
            current.append('\'');
            i++;
          } else if (q == '\'') {
            break;
          }
        }
        continue;
      }
      if (c == '$') {
        int tagEnd = findDollarTagEnd(script, i);
        if (tagEnd > i) {
          String tag = script.substring(i, tagEnd);
          current.append(tag);
          i = tagEnd;
          int close = script.indexOf(tag, i);
          if (close < 0) {
            throw new IllegalArgumentException("Unclosed dollar quote " + tag);
          }
          current.append(script, i, close + tag.length());
          i = close + tag.length();
          continue;
        }
      }
      if (c == ';') {
        out.add(current.toString().trim());
        current.setLength(0);
        i++;
        continue;
      }
      current.append(c);
      i++;
    }
    String tail = current.toString().trim();
    if (!tail.isEmpty()) {
      out.add(tail);
    }
    return out;
  }

  private static int findDollarTagEnd(String script, int start) {
    if (script.charAt(start) != '$') {
      return -1;
    }
    int i = start + 1;
    while (i < script.length()) {
      char c = script.charAt(i);
      if (c == '$') {
        return i + 1;
      }
      if (!(Character.isLetterOrDigit(c) || c == '_')) {
        return -1;
      }
      i++;
    }
    return -1;
  }

  static String readClasspath(String path) {
    try {
      return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
    } catch (IOException ex) {
      throw new IllegalStateException("Could not read " + path, ex);
    }
  }

  private static String nullableInt(Integer value) {
    return value == null ? "NULL" : value.toString();
  }

  private static String escapeLiteral(String value) {
    return value.replace("'", "''");
  }
}
