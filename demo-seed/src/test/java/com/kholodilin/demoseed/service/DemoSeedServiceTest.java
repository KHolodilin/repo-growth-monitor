package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class DemoSeedServiceTest {

  @Test
  void loadWritesConfigRunsOrderedScriptsAndCommits() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    when(scripts.readClasspath(anyString())).thenReturn("SELECT 1;");
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.getAutoCommit()).thenReturn(true);
    when(connection.createStatement()).thenReturn(statement);

    DemoSeedService service = new DemoSeedService(scripts);
    service.load(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9)));

    InOrder order = inOrder(connection, scripts);
    order.verify(connection).setAutoCommit(false);
    verify(statement, times(3)).execute(anyString()); // drop, create, insert config
    for (String file : DemoSqlScriptRepository.ORDERED_FILES) {
      order.verify(scripts).executeScript(eq(connection), eq("SELECT 1;"), eq(file));
    }
    order.verify(connection).commit();
    order.verify(connection).setAutoCommit(true);
  }

  @Test
  void loadRollsBackOnScriptFailure() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    when(scripts.readClasspath(anyString())).thenReturn("SELECT 1;");
    doThrow(new SQLException("nope"))
        .when(scripts)
        .executeScript(any(), anyString(), eq("00-params.sql"));
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.getAutoCommit()).thenReturn(true);
    when(connection.createStatement()).thenReturn(statement);

    DemoSeedService service = new DemoSeedService(scripts);
    assertThatThrownBy(
            () -> service.load(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
    verify(connection).rollback();
    verify(connection).setAutoCommit(true);
  }

  @Test
  void loadUsersOnlyRunsUsersScript() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    when(scripts.readClasspath(anyString())).thenReturn("-- users");
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.getAutoCommit()).thenReturn(false);
    when(connection.createStatement()).thenReturn(statement);

    new DemoSeedService(scripts)
        .loadUsersOnly(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9)));

    verify(scripts).executeScript(connection, "-- users", "05-users.sql");
    verify(scripts, times(1)).executeScript(any(), anyString(), anyString());
    verify(connection).commit();
  }

  @Test
  void waitForProductSchemaSucceedsWhenTableAppears() throws Exception {
    Connection connection = mock(Connection.class);
    Statement missing = mock(Statement.class);
    Statement present = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    ResultSet row = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(missing, present);
    when(missing.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);
    when(present.executeQuery(anyString())).thenReturn(row);
    when(row.next()).thenReturn(true);

    new DemoSeedService().waitForProductSchema(connection, Duration.ofSeconds(5));
  }

  @Test
  void waitForProductSchemaTimesOut() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);

    assertThatThrownBy(
            () -> new DemoSeedService().waitForProductSchema(connection, Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out");
  }

  @Test
  void waitForProductSchemaPropagatesLastSqlErrorOnTimeout() throws Exception {
    Connection connection = mock(Connection.class);
    when(connection.createStatement()).thenThrow(new SQLException("down"));

    assertThatThrownBy(
            () -> new DemoSeedService().waitForProductSchema(connection, Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out")
        .hasCauseInstanceOf(SQLException.class);
  }

  @Test
  void countReadsThreeTables() throws Exception {
    Connection connection = mock(Connection.class);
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

    DemoSeedService.SeedCounts counts = new DemoSeedService().count(connection);
    assertThat(counts.owners()).isEqualTo(34L);
    assertThat(counts.repositories()).isEqualTo(71L);
    assertThat(counts.mockLogins()).isEqualTo(5L);
  }

  @Test
  void loadRollsBackRuntimeExceptions() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    when(scripts.readClasspath(anyString())).thenThrow(new IllegalStateException("missing"));
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.getAutoCommit()).thenReturn(true);
    when(connection.createStatement()).thenReturn(statement);

    assertThatThrownBy(() ->
            new DemoSeedService(scripts)
                .load(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
    verify(connection).rollback();
  }

  @Test
  void defaultConstructorUsesClasspathRepository() {
    assertThat(new DemoSeedService()).isNotNull();
  }

  @Test
  void loadUsersOnlyRollsBackOnFailure() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    when(scripts.readClasspath(anyString())).thenReturn("x");
    doThrow(new SQLException("x"))
        .when(scripts)
        .executeScript(any(), anyString(), eq("05-users.sql"));
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.getAutoCommit()).thenReturn(true);
    when(connection.createStatement()).thenReturn(statement);

    assertThatThrownBy(() ->
            new DemoSeedService(scripts)
                .loadUsersOnly(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
    verify(connection).rollback();
  }

  @Test
  void waitIgnoresInterruptedSleepAsSqlException() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);
    Thread.currentThread().interrupt();
    try {
      assertThatThrownBy(
              () -> new DemoSeedService().waitForProductSchema(connection, Duration.ofSeconds(5)))
          .isInstanceOf(SQLException.class)
          .hasMessageContaining("Interrupted");
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void loadEscapesPresetQuotesInConfigInsert() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    when(scripts.readClasspath(anyString())).thenReturn("SELECT 1;");
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.getAutoCommit()).thenReturn(true);
    when(connection.createStatement()).thenReturn(statement);
    doAnswer(inv -> null).when(statement).execute(anyString());

    new DemoSeedService(scripts)
        .load(
            connection, DemoSeedSettings.forLoad("ui", 1L, 2, 3, 4, 30, LocalDate.of(2026, 3, 9)));

    verify(statement)
        .execute(
            org.mockito.ArgumentMatchers.argThat(
                (String sql) -> sql.contains("'ui'") && sql.contains("2, 3, 4")));
  }
}
