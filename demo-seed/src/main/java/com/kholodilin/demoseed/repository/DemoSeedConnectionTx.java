package com.kholodilin.demoseed.repository;

import java.sql.Connection;
import java.time.LocalDate;
import java.util.Objects;

/**
 * JDBC-backed {@link DemoSeedTx} for one open connection owned by {@link DemoSeedJdbcRepository}.
 */
public final class DemoSeedConnectionTx implements DemoSeedTx {

  private final Connection connection;
  private final DemoSqlScriptExecutor scripts;
  private final DemoSeedJdbcRepository jdbc;

  public DemoSeedConnectionTx(
      Connection connection, DemoSqlScriptExecutor scripts, DemoSeedJdbcRepository jdbc) {
    this.connection = Objects.requireNonNull(connection, "connection");
    this.scripts = Objects.requireNonNull(scripts, "scripts");
    this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
  }

  @Override
  public void executeBootstrapScript(String fileName) throws Exception {
    scripts.executeBootstrapScript(connection, fileName);
  }

  @Override
  public void executeFixtureScript(String fileName) throws Exception {
    scripts.executeFixtureScript(connection, fileName);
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
    jdbc.insertConfig(
        connection, preset, seed, userCount, ownerCount, repositoryCount, historyDays, baseDate);
  }
}
