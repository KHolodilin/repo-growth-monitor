package com.kholodilin.demoseed.repository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** JDBC against product schema readiness and demo_seed_config row binding. */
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

  /**
   * Blocks until {@code public.github_owner} exists or {@code timeout} elapses.
   *
   * <p>Backend Liquibase creates the catalog tables in-process; Compose starts this oneshot after
   * backend liveness, and this poll covers remaining migration lag.
   */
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

  /**
   * Inserts the single {@code demo_seed_config} row with bound parameters (DDL comes from {@code
   * 00-config-schema.sql} via ScriptUtils).
   */
  public void insertConfig(Connection connection, SqlParameterSource params) {
    SingleConnectionDataSource dataSource = new SingleConnectionDataSource(connection, true);
    NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(dataSource);
    named.update(INSERT_CONFIG, params);
  }

  /** Counts seeded catalog rows after fixtures load. */
  public SeedCounts count(Connection connection) throws SQLException {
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
}
