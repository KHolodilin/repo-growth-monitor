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
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class DemoSqlScriptExecutorTest {

  @Test
  void blankDirRejected() {
    DataSource dataSource = mock(DataSource.class);
    DemoSqlScriptExecutor executor = new DemoSqlScriptExecutor(dataSource);
    assertThatThrownBy(() -> executor.execute("  ", "01-first.sql"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void executeRunsClasspathResourceViaSpringPopulator() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.execute(anyString())).thenReturn(false);
    when(statement.getUpdateCount()).thenReturn(-1);
    when(statement.getMoreResults()).thenReturn(false);

    DemoSqlScriptExecutor discovery = new DemoSqlScriptExecutor(dataSource);
    discovery.execute("fixtures/demo-discovery/", "01-first.sql");

    verify(statement).execute(anyString());
  }

  @Test
  void executeRunsBootstrapClasspathResource() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.execute(anyString())).thenReturn(false);
    when(statement.getUpdateCount()).thenReturn(-1);
    when(statement.getMoreResults()).thenReturn(false);

    DemoSqlScriptExecutor executor = new DemoSqlScriptExecutor(dataSource);
    executor.execute("fixtures/bootstrap/", "00-config-schema.sql");

    verify(statement).execute(anyString());
  }

  @Test
  void executeWrapsScriptFailures() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    doThrow(new SQLException("boom")).when(statement).execute(anyString());

    DemoSqlScriptExecutor executor = new DemoSqlScriptExecutor(dataSource);
    assertThatThrownBy(() -> executor.execute("fixtures/demo/", "00-params.sql"))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Failed in 00-params.sql");
  }
}
