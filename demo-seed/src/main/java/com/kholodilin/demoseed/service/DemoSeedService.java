package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedFixturesConfig;
import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/** Orchestrates schema wait then demo SQL fixtures in one transaction. */
public class DemoSeedService {

  /** DDL for {@code demo_seed_config}; applied before the bound-parameter insert. */
  public static final String CONFIG_SCHEMA_SCRIPT = "00-config-schema.sql";

  private final DemoSqlScriptRepository scripts;
  private final DemoSeedJdbcRepository jdbc;

  public DemoSeedService(DemoSqlScriptRepository scripts, DemoSeedJdbcRepository jdbc) {
    this.scripts = scripts;
    this.jdbc = jdbc;
  }

  public DemoSeedService(DemoSqlScriptRepository scripts) {
    this(scripts, new DemoSeedJdbcRepository());
  }

  public DemoSeedService() {
    this(
        new DemoSqlScriptRepository(DemoSeedFixturesConfig.fixturesDir()),
        new DemoSeedJdbcRepository());
  }

  /** Schema readiness lives in {@link DemoSeedJdbcRepository}; service only delegates. */
  public void waitForProductSchema(Connection connection, Duration timeout) throws SQLException {
    jdbc.waitForProductSchema(connection, timeout);
  }

  public void load(Connection connection, DemoSeedSettings settings) throws SQLException {
    boolean previous = connection.getAutoCommit();
    connection.setAutoCommit(false);
    try {
      applyConfig(connection, settings);
      for (String file : scripts.listSqlScripts()) {
        if (CONFIG_SCHEMA_SCRIPT.equals(file)) {
          continue;
        }
        scripts.executeScript(connection, file);
      }
      connection.commit();
    } catch (SQLException | RuntimeException ex) {
      connection.rollback();
      throw ex instanceof SQLException sqlEx ? sqlEx : new SQLException(ex);
    } finally {
      connection.setAutoCommit(previous);
    }
  }

  /** Loads only {@code 05-users.sql} (mock login catalog) for focused ITs. */
  public void loadUsersOnly(Connection connection, DemoSeedSettings settings) throws SQLException {
    boolean previous = connection.getAutoCommit();
    connection.setAutoCommit(false);
    try {
      applyConfig(connection, settings);
      scripts.executeScript(connection, "05-users.sql");
      connection.commit();
    } catch (SQLException | RuntimeException ex) {
      connection.rollback();
      throw ex instanceof SQLException sqlEx ? sqlEx : new SQLException(ex);
    } finally {
      connection.setAutoCommit(previous);
    }
  }

  public SeedCounts count(Connection connection) throws SQLException {
    try (Statement st = connection.createStatement()) {
      long owners = singleLong(st, "SELECT count(*) FROM github_owner");
      long repos = singleLong(st, "SELECT count(*) FROM repository");
      long logins = singleLong(st, "SELECT count(*) FROM demo_mock_login");
      return new SeedCounts(owners, repos, logins);
    }
  }

  public record SeedCounts(long owners, long repositories, long mockLogins) {}

  private void applyConfig(Connection connection, DemoSeedSettings settings) throws SQLException {
    scripts.executeScript(connection, CONFIG_SCHEMA_SCRIPT);
    jdbc.insertConfig(connection, configParams(settings));
  }

  static MapSqlParameterSource configParams(DemoSeedSettings settings) {
    return new MapSqlParameterSource()
        .addValue("preset", settings.preset())
        .addValue("seed", settings.seed())
        .addValue("userCount", settings.userCount())
        .addValue("ownerCount", settings.ownerCount())
        .addValue("repositoryCount", settings.repositoryCount())
        .addValue("historyDays", settings.historyDays())
        .addValue("baseDate", settings.baseDate());
  }

  private static long singleLong(Statement st, String sql) throws SQLException {
    try (ResultSet rs = st.executeQuery(sql)) {
      if (!rs.next()) {
        throw new SQLException("Expected a count row for: " + sql);
      }
      return rs.getLong(1);
    }
  }
}
