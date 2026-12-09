package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.support.ResourcePatternResolver;

/**
 * Locks INFO start/finish per script and ERROR(+exception) on discover/apply/insert/tx/schema-wait
 * failure paths.
 */
class DemoSeedFailureLoggingTest {

  private ListAppender<ILoggingEvent> executorLogs;
  private ListAppender<ILoggingEvent> catalogLogs;
  private ListAppender<ILoggingEvent> configLogs;
  private ListAppender<ILoggingEvent> txLogs;
  private ListAppender<ILoggingEvent> schemaLogs;
  private Logger executorLogger;
  private Logger catalogLogger;
  private Logger configLogger;
  private Logger txLogger;
  private Logger schemaLogger;

  @BeforeEach
  void attachAppenders() {
    executorLogger = (Logger) LoggerFactory.getLogger(DemoSqlScriptExecutor.class);
    catalogLogger = (Logger) LoggerFactory.getLogger(DemoSqlScriptCatalog.class);
    configLogger = (Logger) LoggerFactory.getLogger(DemoSeedConfigRepository.class);
    txLogger = (Logger) LoggerFactory.getLogger(DemoSeedTransactions.class);
    schemaLogger = (Logger) LoggerFactory.getLogger(DemoSeedSchemaRepository.class);
    executorLogs = attach(executorLogger);
    catalogLogs = attach(catalogLogger);
    configLogs = attach(configLogger);
    txLogs = attach(txLogger);
    schemaLogs = attach(schemaLogger);
  }

  @AfterEach
  void detachAppenders() {
    executorLogger.detachAppender(executorLogs);
    catalogLogger.detachAppender(catalogLogs);
    configLogger.detachAppender(configLogs);
    txLogger.detachAppender(txLogs);
    schemaLogger.detachAppender(schemaLogs);
  }

  @Test
  void applyLogsInfoStartFinishAndErrorWithScriptName() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.execute(anyString())).thenReturn(false);
    when(statement.getUpdateCount()).thenReturn(-1);
    when(statement.getMoreResults()).thenReturn(false);

    DemoSqlScriptExecutor executor =
        new DemoSqlScriptExecutor("fixtures/bootstrap/", "fixtures/demo-discovery/");
    executor.executeFixtureScript(connection, "01-first.sql");

    assertThat(messages(executorLogs, Level.INFO))
        .contains("SQL script start: 01-first.sql", "SQL script finish: 01-first.sql");

    doThrow(new SQLException("boom")).when(statement).execute(anyString());
    assertThatThrownBy(() -> executor.executeFixtureScript(connection, "01-first.sql"))
        .isInstanceOf(SQLException.class);

    ILoggingEvent error = last(executorLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("SQL script failed: 01-first.sql");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void discoverLogsErrorWithDirectoryAndException() throws Exception {
    ResourcePatternResolver resolver = mock(ResourcePatternResolver.class);
    when(resolver.getResources(anyString())).thenThrow(new IOException("boom"));
    DemoSqlScriptCatalog catalog =
        new DemoSqlScriptCatalog("fixtures/bootstrap/", "fixtures/demo/", resolver);

    assertThatThrownBy(catalog::listFixtureScripts).isInstanceOf(IllegalStateException.class);

    ILoggingEvent error = last(catalogLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("SQL fixture discovery failed under");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void discoverEmptyLogsErrorWithDirectoryAndException() {
    DemoSqlScriptCatalog catalog =
        new DemoSqlScriptCatalog("fixtures/bootstrap/", "fixtures/demo/");

    assertThatThrownBy(() -> catalog.listSqlScripts("fixtures/demo-discovery/nested/missing/"))
        .isInstanceOf(IllegalStateException.class);

    ILoggingEvent error = last(catalogLogs, Level.ERROR);
    assertThat(error.getFormattedMessage())
        .contains("SQL fixture discovery found no scripts under");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void insertLogsErrorWithDemoSeedConfigNameAndException() throws Exception {
    Connection connection = mock(Connection.class);
    PreparedStatement prepared = mock(PreparedStatement.class);
    when(connection.prepareStatement(contains("INSERT INTO demo_seed_config")))
        .thenReturn(prepared);
    when(prepared.executeUpdate()).thenThrow(new SQLException("constraint"));
    DemoSeedConfigRepository config = new DemoSeedConfigRepository();

    assertThatThrownBy(
            () -> config.insertConfig(connection, "ui", 1L, 2, 3, 4, 30, LocalDate.of(2026, 3, 9)))
        .isInstanceOf(RuntimeException.class);

    ILoggingEvent error = last(configLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("demo_seed_config insert failed");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void transactionLogsErrorWithException() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.getAutoCommit()).thenReturn(true);
    doThrow(new SQLException("boom")).when(scripts).executeFixtureScript(connection, "bad.sql");
    DemoSeedTransactions transactions =
        new DemoSeedTransactions(dataSource, scripts, new DemoSeedConfigRepository());

    assertThatThrownBy(() -> transactions.inTransaction(tx -> tx.executeFixtureScript("bad.sql")))
        .isInstanceOf(SQLException.class);

    ILoggingEvent error = last(txLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("Demo seed transaction failed");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void schemaWaitTimeoutLogsErrorWithGithubOwnerAndException() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);
    DemoSeedSchemaRepository schema = new DemoSeedSchemaRepository(dataSource);

    assertThatThrownBy(() -> schema.waitForProductSchema(Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out");

    ILoggingEvent error = last(schemaLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("Schema wait timed out (github_owner");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void schemaWaitConnectionFailureLogsErrorWithGithubOwnerAndException() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    when(dataSource.getConnection()).thenThrow(new SQLException("down"));
    DemoSeedSchemaRepository schema = new DemoSeedSchemaRepository(dataSource);

    assertThatThrownBy(() -> schema.waitForProductSchema(Duration.ofSeconds(1)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("down");

    ILoggingEvent error = last(schemaLogs, Level.ERROR);
    assertThat(error.getFormattedMessage())
        .contains("Schema wait failed to obtain connection (github_owner)");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void transactionConnectionFailureLogsErrorWithException() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    when(dataSource.getConnection()).thenThrow(new SQLException("down"));
    DemoSeedTransactions transactions =
        new DemoSeedTransactions(
            dataSource, mock(DemoSqlScriptExecutor.class), new DemoSeedConfigRepository());

    assertThatThrownBy(() -> transactions.inTransaction(tx -> {}))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("down");

    ILoggingEvent error = last(txLogs, Level.ERROR);
    assertThat(error.getFormattedMessage())
        .contains("Demo seed transaction failed to obtain connection");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  private static ListAppender<ILoggingEvent> attach(Logger logger) {
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    logger.setLevel(Level.INFO);
    return appender;
  }

  private static List<String> messages(ListAppender<ILoggingEvent> appender, Level level) {
    return appender.list.stream()
        .filter(event -> event.getLevel() == level)
        .map(ILoggingEvent::getFormattedMessage)
        .toList();
  }

  private static ILoggingEvent last(ListAppender<ILoggingEvent> appender, Level level) {
    List<ILoggingEvent> events =
        appender.list.stream().filter(event -> event.getLevel() == level).toList();
    assertThat(events).isNotEmpty();
    return events.getLast();
  }
}
