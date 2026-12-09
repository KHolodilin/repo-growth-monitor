package com.kholodilin.demoseed.repository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Repository;

/** JDBC against product schema readiness and demo_seed_config row binding. */
@Repository
public class DemoSeedJdbcRepository {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedJdbcRepository.class);

  private static final String INSERT_CONFIG =
      """
      INSERT INTO demo_seed_config (
        preset, seed, user_count, owner_count, repository_count, history_days, base_date
      ) VALUES (
        :preset, :seed, :userCount, :ownerCount, :repositoryCount, :historyDays, :baseDate
      )
      """;

  private final DataSource dataSource;
  private final DemoSqlScriptRepository scripts;
  private final Clock clock;

  @Autowired
  public DemoSeedJdbcRepository(DataSource dataSource, DemoSqlScriptRepository scripts) {
    this(dataSource, scripts, Clock.systemUTC());
  }

  public DemoSeedJdbcRepository(
      DataSource dataSource, DemoSqlScriptRepository scripts, Clock clock) {
    this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    this.scripts = Objects.requireNonNull(scripts, "scripts");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  /**
   * Blocks until {@code public.github_owner} exists or {@code timeout} elapses.
   *
   * <p>Backend Liquibase creates the catalog tables in-process; Compose starts this oneshot after
   * backend liveness, and this poll covers remaining migration lag.
   */
  public void waitForProductSchema(Duration timeout) throws SQLException {
    try (Connection connection = dataSource.getConnection()) {
      waitForProductSchema(connection, timeout);
    }
  }

  void waitForProductSchema(Connection connection, Duration timeout) throws SQLException {
    Instant deadline = clock.instant().plus(timeout);
    SQLException last = null;
    while (clock.instant().isBefore(deadline)) {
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
        SQLException interrupted = new SQLException("Interrupted while waiting for schema", ie);
        log.error("Schema wait interrupted (github_owner)", interrupted);
        throw interrupted;
      }
    }
    if (last != null) {
      SQLException timedOut = new SQLException("Timed out waiting for Liquibase schema", last);
      log.error("Schema wait timed out (github_owner)", timedOut);
      throw timedOut;
    }
    SQLException missing =
        new SQLException("Timed out waiting for Liquibase schema (github_owner missing)");
    log.error("Schema wait timed out (github_owner missing)", missing);
    throw missing;
  }

  /** Runs {@code work} on one connection with commit/rollback owned here. */
  public void inTransaction(DemoSeedTxWork work) throws SQLException {
    try (Connection connection = dataSource.getConnection()) {
      boolean previous = connection.getAutoCommit();
      connection.setAutoCommit(false);
      try {
        work.execute(new ConnectionTx(connection));
        connection.commit();
      } catch (SQLException ex) {
        connection.rollback();
        log.error("Demo seed transaction failed", ex);
        throw ex;
      } catch (Exception ex) {
        connection.rollback();
        SQLException wrapped =
            ex instanceof RuntimeException runtime
                ? new SQLException(runtime)
                : new SQLException(ex);
        log.error("Demo seed transaction failed", wrapped);
        throw wrapped;
      } finally {
        connection.setAutoCommit(previous);
      }
    }
  }

  /**
   * Inserts the single {@code demo_seed_config} row with bound parameters (DDL comes from {@code
   * 00-config-schema.sql} via ScriptUtils).
   */
  void insertConfig(
      Connection connection,
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate) {
    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("preset", preset)
            .addValue("seed", seed)
            .addValue("userCount", userCount)
            .addValue("ownerCount", ownerCount)
            .addValue("repositoryCount", repositoryCount)
            .addValue("historyDays", historyDays)
            .addValue("baseDate", baseDate);
    try {
      SingleConnectionDataSource single = new SingleConnectionDataSource(connection, true);
      NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(single);
      named.update(INSERT_CONFIG, params);
    } catch (RuntimeException ex) {
      log.error("demo_seed_config insert failed", ex);
      throw ex;
    }
  }

  /** Counts seeded catalog rows after fixtures load. */
  public SeedCounts count() throws SQLException {
    try (Connection connection = dataSource.getConnection()) {
      return count(connection);
    }
  }

  SeedCounts count(Connection connection) throws SQLException {
    try (Statement st = connection.createStatement()) {
      long owners = singleLong(st, "SELECT count(*) FROM github_owner");
      long repos = singleLong(st, "SELECT count(*) FROM repository");
      long logins = singleLong(st, "SELECT count(*) FROM demo_mock_login");
      return new SeedCounts(owners, repos, logins);
    }
  }

  public record SeedCounts(long owners, long repositories, long mockLogins) {}

  private static long singleLong(Statement st, String sql) throws SQLException {
    try (ResultSet rs = st.executeQuery(sql)) {
      if (!rs.next()) {
        throw new SQLException("Expected a count row for: " + sql);
      }
      return rs.getLong(1);
    }
  }

  private final class ConnectionTx implements DemoSeedTx {
    private final Connection connection;

    private ConnectionTx(Connection connection) {
      this.connection = connection;
    }

    @Override
    public void executeScript(String fileName) throws Exception {
      scripts.executeScript(connection, fileName);
    }

    @Override
    public void insertConfig(
        String preset,
        long seed,
        Integer userCount,
        Integer ownerCount,
        Integer repositoryCount,
        int historyDays,
        LocalDate baseDate) {
      DemoSeedJdbcRepository.this.insertConfig(
          connection, preset, seed, userCount, ownerCount, repositoryCount, historyDays, baseDate);
    }
  }
}
