package com.kholodilin.demoseed.repository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/** Polls product schema readiness ({@code public.github_owner}). */
@Repository
public class DemoSeedSchemaRepository {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedSchemaRepository.class);

  private final DataSource dataSource;
  private final Clock clock;

  @Autowired
  public DemoSeedSchemaRepository(DataSource dataSource) {
    this(dataSource, Clock.systemUTC());
  }

  public DemoSeedSchemaRepository(DataSource dataSource, Clock clock) {
    this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  /**
   * Blocks until {@code public.github_owner} exists or {@code timeout} elapses.
   *
   * <p>Backend Liquibase creates the catalog tables in-process; Compose starts this oneshot after
   * backend liveness, and this poll covers remaining migration lag.
   */
  public void waitForProductSchema(Duration timeout) throws SQLException {
    Connection connection;
    try {
      connection = dataSource.getConnection();
    } catch (SQLException ex) {
      log.error("Schema wait failed to obtain connection (github_owner)", ex);
      throw ex;
    }
    try (connection) {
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
}
