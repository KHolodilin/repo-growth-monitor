package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DemoSeedSchemaWaiterTest {

  private DataSource dataSource;
  private Connection connection;
  private DemoSeedSchemaWaiter schemaWaiter;

  @BeforeEach
  void setUp() throws Exception {
    dataSource = mock(DataSource.class);
    connection = mock(Connection.class);
    when(dataSource.getConnection()).thenReturn(connection);
    schemaWaiter = new DemoSeedSchemaWaiter(dataSource, Clock.systemUTC());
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

    schemaWaiter.waitForProductSchema(Duration.ofSeconds(5));
  }

  @Test
  void waitForProductSchemaTimesOut() throws Exception {
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);

    assertThatThrownBy(() -> schemaWaiter.waitForProductSchema(Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out");
  }

  @Test
  void waitForProductSchemaPropagatesLastSqlErrorOnTimeout() throws Exception {
    when(connection.createStatement()).thenThrow(new SQLException("down"));

    assertThatThrownBy(() -> schemaWaiter.waitForProductSchema(Duration.ofMillis(10)))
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
      assertThatThrownBy(() -> schemaWaiter.waitForProductSchema(Duration.ofSeconds(5)))
          .isInstanceOf(SQLException.class)
          .hasMessageContaining("Interrupted");
    } finally {
      Thread.interrupted();
    }
  }
}
