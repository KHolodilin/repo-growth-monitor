package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;

class DemoSqlScriptExecutorTest {

  private final DemoSqlScriptExecutor executor = new DemoSqlScriptExecutor("fixtures/demo/");

  @Test
  void blankFixturesDirRejected() {
    assertThatThrownBy(() -> new DemoSqlScriptExecutor("  "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void executeScriptRunsClasspathResourceViaSpringPopulator() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    // ScriptUtils loops getMoreResults/getUpdateCount until updateCount == -1.
    when(statement.execute(anyString())).thenReturn(false);
    when(statement.getUpdateCount()).thenReturn(-1);
    when(statement.getMoreResults()).thenReturn(false);

    DemoSqlScriptExecutor discovery = new DemoSqlScriptExecutor("fixtures/demo-discovery/");
    discovery.executeScript(connection, "01-first.sql");

    verify(statement).execute(anyString());
  }

  @Test
  void executeScriptWrapsScriptFailures() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    doThrow(new SQLException("boom")).when(statement).execute(anyString());

    assertThatThrownBy(() -> executor.executeScript(connection, "seed.sql"))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Failed in seed.sql");
  }
}
