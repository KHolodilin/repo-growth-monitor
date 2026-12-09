package com.kholodilin.demoseed.repository;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads classpath {@code fixtures/demo/*.sql} and executes them with a dollar-quote-aware splitter
 * so {@code DO $$ … $$} blocks survive JDBC.
 */
public class DemoSqlScriptRepository {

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

  public String readClasspath(String path) {
    ClassLoader loader = Thread.currentThread().getContextClassLoader();
    if (loader == null) {
      loader = DemoSqlScriptRepository.class.getClassLoader();
    }
    try (InputStream in = loader.getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException("Could not read " + path);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException ex) {
      throw new IllegalStateException("Could not read " + path, ex);
    }
  }

  public void executeScript(Connection connection, String script, String label)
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
  public List<String> splitStatements(String script) {
    List<String> out = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    int i = 0;
    int n = script.length();
    while (i < n) {
      char c = script.charAt(i);
      int skipped = skipComment(script, i);
      if (skipped > i) {
        i = skipped;
        continue;
      }
      if (c == '\'') {
        i = appendSingleQuoted(script, i, current);
        continue;
      }
      if (c == '$') {
        int advanced = appendDollarQuoted(script, i, current);
        if (advanced > i) {
          i = advanced;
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

  private static int skipComment(String script, int start) {
    if (start + 1 >= script.length()) {
      return start;
    }
    char c = script.charAt(start);
    char n = script.charAt(start + 1);
    if (c == '-' && n == '-') {
      int end = script.indexOf('\n', start);
      return end < 0 ? script.length() : end + 1;
    }
    if (c == '/' && n == '*') {
      int end = script.indexOf("*/", start + 2);
      if (end < 0) {
        throw new IllegalArgumentException("Unclosed block comment");
      }
      return end + 2;
    }
    return start;
  }

  private static int appendSingleQuoted(String script, int start, StringBuilder current) {
    int i = start;
    int n = script.length();
    current.append(script.charAt(i));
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
    return i;
  }

  private static int appendDollarQuoted(String script, int start, StringBuilder current) {
    int tagEnd = findDollarTagEnd(script, start);
    if (tagEnd <= start) {
      return start;
    }
    String tag = script.substring(start, tagEnd);
    current.append(tag);
    int close = script.indexOf(tag, tagEnd);
    if (close < 0) {
      throw new IllegalArgumentException("Unclosed dollar quote " + tag);
    }
    current.append(script, tagEnd, close + tag.length());
    return close + tag.length();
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
}
