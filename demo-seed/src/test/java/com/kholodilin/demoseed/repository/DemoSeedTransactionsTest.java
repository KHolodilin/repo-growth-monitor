package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class DemoSeedTransactionsTest {

  private DataSource dataSource;
  private Connection connection;
  private DemoSqlScriptExecutor scripts;
  private DemoSeedTransactions transactions;

  @BeforeEach
  void setUp() throws Exception {
    dataSource = mock(DataSource.class);
    connection = mock(Connection.class);
    scripts = mock(DemoSqlScriptExecutor.class);
    when(dataSource.getConnection()).thenReturn(connection);
    transactions = new DemoSeedTransactions(dataSource, scripts, new DemoSeedConfigRepository());
  }

  @Test
  void inTransactionCommitsAndRunsScripts() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);

    transactions.inTransaction(tx -> tx.executeFixtureScript("00-a.sql"));

    InOrder order = inOrder(connection, scripts);
    order.verify(connection).setAutoCommit(false);
    order.verify(scripts).executeFixtureScript(connection, "00-a.sql");
    order.verify(connection).commit();
    order.verify(connection).setAutoCommit(true);
  }

  @Test
  void inTransactionRollsBackOnScriptFailure() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);
    doThrow(new SQLException("boom")).when(scripts).executeFixtureScript(connection, "bad.sql");

    assertThatThrownBy(() -> transactions.inTransaction(tx -> tx.executeFixtureScript("bad.sql")))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("boom");
    verify(connection).rollback();
    verify(connection).setAutoCommit(true);
  }

  @Test
  void inTransactionWrapsRuntimeFailures() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);

    assertThatThrownBy(() ->
            transactions.inTransaction(tx -> {
              throw new IllegalStateException("missing");
            }))
        .isInstanceOf(SQLException.class)
        .hasCauseInstanceOf(IllegalStateException.class);
    verify(connection).rollback();
  }

  @Test
  void inTransactionWrapsCheckedFailures() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);

    assertThatThrownBy(() ->
            transactions.inTransaction(tx -> {
              throw new Exception("checked");
            }))
        .isInstanceOf(SQLException.class)
        .hasCauseInstanceOf(Exception.class);
    verify(connection).rollback();
  }

  @Test
  void inTransactionInsertConfigDelegates() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);
    PreparedStatement prepared = mock(PreparedStatement.class);
    when(connection.prepareStatement(contains("INSERT INTO demo_seed_config")))
        .thenReturn(prepared);
    when(prepared.executeUpdate()).thenReturn(1);

    transactions.inTransaction(
        tx -> tx.insertConfig("ui", 1L, 2, 3, 4, 30, LocalDate.of(2026, 3, 9)));

    verify(prepared).executeUpdate();
    verify(connection).commit();
  }
}
