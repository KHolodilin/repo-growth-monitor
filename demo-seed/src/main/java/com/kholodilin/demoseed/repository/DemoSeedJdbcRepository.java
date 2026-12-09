package com.kholodilin.demoseed.repository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** JDBC probes against the product schema (Liquibase readiness for the oneshot). */
public class DemoSeedJdbcRepository {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedJdbcRepository.class);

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
}
