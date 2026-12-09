package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Applies demo SQL fixtures in one transaction after optional schema wait. */
public class DemoSeedService {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedService.class);

  private final DemoSqlScriptRepository scripts;

  public DemoSeedService(DemoSqlScriptRepository scripts) {
    this.scripts = scripts;
  }

  public DemoSeedService() {
    this(new DemoSqlScriptRepository());
  }

  public void load(Connection connection, DemoSeedSettings settings) throws SQLException {
    boolean previous = connection.getAutoCommit();
    connection.setAutoCommit(false);
    try {
      writeConfig(connection, settings);
      for (String file : DemoSqlScriptRepository.ORDERED_FILES) {
        scripts.executeScript(
            connection, scripts.readClasspath(DemoSqlScriptRepository.CLASSPATH_DIR + file), file);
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
      writeConfig(connection, settings);
      scripts.executeScript(
          connection,
          scripts.readClasspath(DemoSqlScriptRepository.CLASSPATH_DIR + "05-users.sql"),
          "05-users.sql");
      connection.commit();
    } catch (SQLException | RuntimeException ex) {
      connection.rollback();
      throw ex instanceof SQLException sqlEx ? sqlEx : new SQLException(ex);
    } finally {
      connection.setAutoCommit(previous);
    }
  }

  public void waitForProductSchema(Connection connection, Duration timeout) throws SQLException {
    Instant deadline = Instant.now().plus(timeout);
    SQLException last = null;
    while (Instant.now().isBefore(deadline)) {
      try (Statement st = connection.createStatement();
          ResultSet rs =
              st.executeQuery(
                  """
                  SELECT 1
                  FROM information_schema.tables
                  WHERE table_schema = 'public' AND table_name = 'github_owner'
                  """)) {
        if (rs.next()) {
          log.info("Product schema ready (github_owner present)");
          return;
        }
      } catch (SQLException ex) {
        last = ex;
      }
      try {
        Thread.sleep(2000L);
      } catch (InterruptedException ie) {
        Thread.currentThread().interrupt();
        throw new SQLException("Interrupted while waiting for schema", ie);
      }
    }
    if (last != null) {
      throw new SQLException("Timed out waiting for Liquibase schema", last);
    }
    throw new SQLException("Timed out waiting for Liquibase schema (github_owner missing)");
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

  private void writeConfig(Connection connection, DemoSeedSettings settings) throws SQLException {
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
      String insert =
          """
          INSERT INTO demo_seed_config (
            preset, seed, user_count, owner_count, repository_count, history_days, base_date
          ) VALUES (
            '__PRESET__', __SEED__, __USERS__, __OWNERS__, __REPOS__, __HISTORY__, DATE '__BASE__'
          )
          """
              .replace("__PRESET__", escapeLiteral(settings.preset()))
              .replace("__SEED__", Long.toString(settings.seed()))
              .replace("__USERS__", nullableInt(settings.userCount()))
              .replace("__OWNERS__", nullableInt(settings.ownerCount()))
              .replace("__REPOS__", nullableInt(settings.repositoryCount()))
              .replace("__HISTORY__", Integer.toString(settings.historyDays()))
              .replace("__BASE__", settings.baseDate().toString());
      st.execute(insert);
    }
  }

  private static long singleLong(Statement st, String sql) throws SQLException {
    try (ResultSet rs = st.executeQuery(sql)) {
      if (!rs.next()) {
        throw new SQLException("Expected a count row for: " + sql);
      }
      return rs.getLong(1);
    }
  }

  private static String nullableInt(Integer value) {
    return value == null ? "NULL" : value.toString();
  }

  private static String escapeLiteral(String value) {
    return value.replace("'", "''");
  }
}
