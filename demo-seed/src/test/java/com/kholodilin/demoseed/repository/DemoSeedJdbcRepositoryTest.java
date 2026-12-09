package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

class DemoSeedJdbcRepositoryTest {

  private DataSource dataSource;
  private Connection connection;
  private DemoSqlScriptRepository scripts;
  private DemoSeedJdbcRepository jdbc;

  @BeforeEach
  void setUp() throws Exception {
    dataSource = mock(DataSource.class);
    connection = mock(Connection.class);
    scripts = mock(DemoSqlScriptRepository.class);
    when(dataSource.getConnection()).thenReturn(connection);
    jdbc = new DemoSeedJdbcRepository(dataSource, scripts);
  }

  @Test
  void waitForProductSchemaSucceedsWhenTableAppears() throws Exception {
    Statement missing = mock(Statement.class);
    Statement present = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    ResultSet row = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(missing, present);
    when(missing.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);
    when(present.executeQuery(anyString())).thenReturn(row);
    when(row.next()).thenReturn(true);

    jdbc.waitForProductSchema(Duration.ofSeconds(5));
  }

  @Test
  void waitForProductSchemaTimesOut() throws Exception {
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);

    assertThatThrownBy(() -> jdbc.waitForProductSchema(Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out");
  }

  @Test
  void waitForProductSchemaPropagatesLastSqlErrorOnTimeout() throws Exception {
    when(connection.createStatement()).thenThrow(new SQLException("down"));

    assertThatThrownBy(() -> jdbc.waitForProductSchema(Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out")
        .hasCauseInstanceOf(SQLException.class);
  }

  @Test
  void waitIgnoresInterruptedSleepAsSqlException() throws Exception {
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);
    Thread.currentThread().interrupt();
    try {
      assertThatThrownBy(() -> jdbc.waitForProductSchema(Duration.ofSeconds(5)))
          .isInstanceOf(SQLException.class)
          .hasMessageContaining("Interrupted");
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void insertConfigBindsPresetAndCounts() throws Exception {
    PreparedStatement prepared = mock(PreparedStatement.class);
    when(connection.prepareStatement(contains("INSERT INTO demo_seed_config")))
        .thenReturn(prepared);
    when(prepared.executeUpdate()).thenReturn(1);

    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("preset", "ui")
            .addValue("seed", 1L)
            .addValue("userCount", 2)
            .addValue("ownerCount", 3)
            .addValue("repositoryCount", 4)
            .addValue("historyDays", 30)
            .addValue("baseDate", LocalDate.of(2026, 3, 9));
    jdbc.insertConfig(connection, params);

    verify(connection).prepareStatement(contains("INSERT INTO demo_seed_config"));
    verify(prepared).setString(1, "ui");
    verify(prepared).setObject(eq(2), eq(1L));
    verify(prepared).setObject(eq(3), eq(2));
    verify(prepared).setObject(eq(4), eq(3));
    verify(prepared).setObject(eq(5), eq(4));
    verify(prepared).setObject(eq(6), eq(30));
    verify(prepared).setObject(eq(7), eq(LocalDate.of(2026, 3, 9)));
    verify(prepared).executeUpdate();
  }

  @Test
  void insertConfigFailurePropagates() throws Exception {
    PreparedStatement prepared = mock(PreparedStatement.class);
    when(connection.prepareStatement(contains("INSERT INTO demo_seed_config")))
        .thenReturn(prepared);
    when(prepared.executeUpdate()).thenThrow(new SQLException("constraint"));

    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("preset", "ui")
            .addValue("seed", 1L)
            .addValue("userCount", 2)
            .addValue("ownerCount", 3)
            .addValue("repositoryCount", 4)
            .addValue("historyDays", 30)
            .addValue("baseDate", LocalDate.of(2026, 3, 9));

    assertThatThrownBy(() -> jdbc.insertConfig(connection, params))
        .isInstanceOf(RuntimeException.class)
        .hasRootCauseInstanceOf(SQLException.class);
  }

  @Test
  void countReadsThreeTables() throws Exception {
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    ResultSet owners = mock(ResultSet.class);
    ResultSet repos = mock(ResultSet.class);
    ResultSet logins = mock(ResultSet.class);
    when(statement.executeQuery(anyString())).thenReturn(owners, repos, logins);
    when(owners.next()).thenReturn(true);
    when(repos.next()).thenReturn(true);
    when(logins.next()).thenReturn(true);
    when(owners.getLong(1)).thenReturn(34L);
    when(repos.getLong(1)).thenReturn(71L);
    when(logins.getLong(1)).thenReturn(5L);

    DemoSeedJdbcRepository.SeedCounts counts = jdbc.count();
    assertThat(counts.owners()).isEqualTo(34L);
    assertThat(counts.repositories()).isEqualTo(71L);
    assertThat(counts.mockLogins()).isEqualTo(5L);
  }

  @Test
  void countFailsWhenQueryReturnsNoRow() throws Exception {
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);

    assertThatThrownBy(() -> jdbc.count())
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Expected a count row");
  }

  @Test
  void inTransactionCommitsAndRunsScripts() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);

    jdbc.inTransaction(tx -> tx.executeScript("00-a.sql"));

    InOrder order = inOrder(connection, scripts);
    order.verify(connection).setAutoCommit(false);
    order.verify(scripts).executeScript(connection, "00-a.sql");
    order.verify(connection).commit();
    order.verify(connection).setAutoCommit(true);
  }

  @Test
  void inTransactionRollsBackOnScriptFailure() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);
    doThrow(new SQLException("boom")).when(scripts).executeScript(connection, "bad.sql");

    assertThatThrownBy(() -> jdbc.inTransaction(tx -> tx.executeScript("bad.sql")))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("boom");
    verify(connection).rollback();
    verify(connection).setAutoCommit(true);
  }

  @Test
  void inTransactionWrapsRuntimeFailures() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);

    assertThatThrownBy(
            () ->
                jdbc.inTransaction(
                    tx -> {
                      throw new IllegalStateException("missing");
                    }))
        .isInstanceOf(SQLException.class)
        .hasCauseInstanceOf(IllegalStateException.class);
    verify(connection).rollback();
  }

  @Test
  void inTransactionWrapsCheckedFailures() throws Exception {
    when(connection.getAutoCommit()).thenReturn(true);

    assertThatThrownBy(
            () ->
                jdbc.inTransaction(
                    tx -> {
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

    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("preset", "ui")
            .addValue("seed", 1L)
            .addValue("userCount", 2)
            .addValue("ownerCount", 3)
            .addValue("repositoryCount", 4)
            .addValue("historyDays", 30)
            .addValue("baseDate", LocalDate.of(2026, 3, 9));

    jdbc.inTransaction(tx -> tx.insertConfig(params));

    verify(prepared).executeUpdate();
    verify(connection).commit();
  }
}
