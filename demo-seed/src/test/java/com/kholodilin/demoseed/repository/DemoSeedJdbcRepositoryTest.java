package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class DemoSeedJdbcRepositoryTest {

  private final DemoSeedJdbcRepository jdbc = new DemoSeedJdbcRepository();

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

    jdbc.waitForProductSchema(connection, Duration.ofSeconds(5));
  }

  @Test
  void waitForProductSchemaTimesOut() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);

    assertThatThrownBy(() -> jdbc.waitForProductSchema(connection, Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out");
  }

  @Test
  void waitForProductSchemaPropagatesLastSqlErrorOnTimeout() throws Exception {
    Connection connection = mock(Connection.class);
    when(connection.createStatement()).thenThrow(new SQLException("down"));

    assertThatThrownBy(() -> jdbc.waitForProductSchema(connection, Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out")
        .hasCauseInstanceOf(SQLException.class);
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
      assertThatThrownBy(() -> jdbc.waitForProductSchema(connection, Duration.ofSeconds(5)))
          .isInstanceOf(SQLException.class)
          .hasMessageContaining("Interrupted");
    } finally {
      Thread.interrupted();
    }
  }
}
