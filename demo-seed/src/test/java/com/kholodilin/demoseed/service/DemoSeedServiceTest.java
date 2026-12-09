package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class DemoSeedServiceTest {

  @Test
  void loadAppliesConfigSchemaThenBoundInsertThenDiscoveredScripts() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    when(scripts.listSqlScripts())
        .thenReturn(List.of("00-config-schema.sql", "00-a.sql", "10-b.sql"));
    Connection connection = mock(Connection.class);
    when(connection.getAutoCommit()).thenReturn(true);

    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));
    new DemoSeedService(scripts, jdbc).load(connection, settings);

    InOrder order = inOrder(connection, scripts, jdbc);
    order.verify(connection).setAutoCommit(false);
    order.verify(scripts).executeScript(connection, "00-config-schema.sql");
    order.verify(jdbc).insertConfig(eq(connection), any());
    order.verify(scripts).listSqlScripts();
    order.verify(scripts).executeScript(connection, "00-a.sql");
    order.verify(scripts).executeScript(connection, "10-b.sql");
    order.verify(connection).commit();
    order.verify(connection).setAutoCommit(true);
    verify(scripts, times(1)).executeScript(connection, "00-config-schema.sql");
  }

  @Test
  void loadRollsBackOnScriptFailure() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    when(scripts.listSqlScripts()).thenReturn(List.of("00-params.sql"));
    doThrow(new SQLException("nope")).when(scripts).executeScript(any(), eq("00-params.sql"));
    Connection connection = mock(Connection.class);
    when(connection.getAutoCommit()).thenReturn(true);

    assertThatThrownBy(() ->
            new DemoSeedService(scripts, jdbc)
                .load(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
    verify(connection).rollback();
    verify(connection).setAutoCommit(true);
  }

  @Test
  void loadUsersOnlyRunsSchemaInsertAndUsersScript() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    Connection connection = mock(Connection.class);
    when(connection.getAutoCommit()).thenReturn(false);
    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));

    new DemoSeedService(scripts, jdbc).loadUsersOnly(connection, settings);

    InOrder order = inOrder(scripts, jdbc);
    order.verify(scripts).executeScript(connection, "00-config-schema.sql");
    order.verify(jdbc).insertConfig(eq(connection), any());
    order.verify(scripts).executeScript(connection, "05-users.sql");
    verify(scripts, times(2)).executeScript(any(), anyString());
    verify(connection).commit();
  }

  @Test
  void waitForProductSchemaDelegatesToJdbcRepository() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    Connection connection = mock(Connection.class);
    Duration timeout = Duration.ofSeconds(3);

    new DemoSeedService(scripts, jdbc).waitForProductSchema(connection, timeout);

    verify(jdbc).waitForProductSchema(connection, timeout);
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
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    when(scripts.listSqlScripts()).thenThrow(new IllegalStateException("missing"));
    Connection connection = mock(Connection.class);
    when(connection.getAutoCommit()).thenReturn(true);

    assertThatThrownBy(() ->
            new DemoSeedService(scripts, jdbc)
                .load(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
    verify(connection).rollback();
  }

  @Test
  void defaultConstructorUsesClasspathRepository() {
    assertThat(new DemoSeedService()).isNotNull();
  }

  @Test
  void scriptsOnlyConstructorWiresDefaultJdbc() {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    assertThat(new DemoSeedService(scripts)).isNotNull();
  }

  @Test
  void countFailsWhenQueryReturnsNoRow() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);

    assertThatThrownBy(() -> new DemoSeedService().count(connection))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Expected a count row");
  }

  @Test
  void configParamsBindSettings() {
    DemoSeedSettings settings =
        DemoSeedSettings.forLoad("ui", 9L, 1, 2, 3, 30, LocalDate.of(2026, 3, 9));
    var params = DemoSeedService.configParams(settings);
    assertThat(params.getValue("preset")).isEqualTo("ui");
    assertThat(params.getValue("seed")).isEqualTo(9L);
    assertThat(params.getValue("userCount")).isEqualTo(1);
    assertThat(params.getValue("baseDate")).isEqualTo(LocalDate.of(2026, 3, 9));
  }

  @Test
  void loadUsersOnlyRollsBackOnFailure() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    doThrow(new SQLException("x")).when(scripts).executeScript(any(), eq("05-users.sql"));
    Connection connection = mock(Connection.class);
    when(connection.getAutoCommit()).thenReturn(true);

    assertThatThrownBy(() ->
            new DemoSeedService(scripts, jdbc)
                .loadUsersOnly(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
    verify(connection).rollback();
  }
}
