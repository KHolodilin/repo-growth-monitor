package com.kholodilin.demoseed.repository;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

/** Owns JDBC connection commit/rollback for a single demo-seed transaction. */
@Repository
public class DemoSeedTransactions {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedTransactions.class);

  private final DataSource dataSource;
  private final DemoSqlScriptExecutor scripts;
  private final DemoSeedConfigRepository config;

  public DemoSeedTransactions(
      DataSource dataSource, DemoSqlScriptExecutor scripts, DemoSeedConfigRepository config) {
    this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    this.scripts = Objects.requireNonNull(scripts, "scripts");
    this.config = Objects.requireNonNull(config, "config");
  }

  /** Runs {@code work} on one connection with commit/rollback owned here. */
  public void inTransaction(DemoSeedTxWork work) throws SQLException {
    Connection connection;
    try {
      connection = dataSource.getConnection();
    } catch (SQLException ex) {
      log.error("Demo seed transaction failed to obtain connection", ex);
      throw ex;
    }
    try (connection) {
      boolean previous = connection.getAutoCommit();
      connection.setAutoCommit(false);
      try {
        work.execute(new DemoSeedConnectionTx(connection, scripts, config));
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
}
