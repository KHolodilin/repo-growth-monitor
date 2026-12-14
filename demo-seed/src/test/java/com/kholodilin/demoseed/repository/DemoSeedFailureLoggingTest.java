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
import com.kholodilin.demoseed.model.DemoSeedSettings;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternUtils;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Locks INFO start/finish per script and ERROR(+exception) on {@link DemoSqlScriptScanner}, {@link
 * DemoSqlScriptExecutor}, {@link DemoSeedParameterInserter}, and {@link DemoSeedSchemaWaiter}
 * failure paths.
 */
class DemoSeedFailureLoggingTest {

  private ListAppender<ILoggingEvent> executorLogs;
  private ListAppender<ILoggingEvent> scannerLogs;
  private ListAppender<ILoggingEvent> paramInserterLogs;
  private ListAppender<ILoggingEvent> schemaWaiterLogs;
  private Logger executorLogger;
  private Logger scannerLogger;
  private Logger paramInserterLogger;
  private Logger schemaWaiterLogger;

  @BeforeEach
  void attachAppenders() {
    executorLogger = (Logger) LoggerFactory.getLogger(DemoSqlScriptExecutor.class);
    scannerLogger = (Logger) LoggerFactory.getLogger(DemoSqlScriptScanner.class);
    paramInserterLogger = (Logger) LoggerFactory.getLogger(DemoSeedParameterInserter.class);
    schemaWaiterLogger = (Logger) LoggerFactory.getLogger(DemoSeedSchemaWaiter.class);
    executorLogs = attach(executorLogger);
    scannerLogs = attach(scannerLogger);
    paramInserterLogs = attach(paramInserterLogger);
    schemaWaiterLogs = attach(schemaWaiterLogger);
  }

  @AfterEach
  void detachAppenders() {
    executorLogger.detachAppender(executorLogs);
    scannerLogger.detachAppender(scannerLogs);
    paramInserterLogger.detachAppender(paramInserterLogs);
    schemaWaiterLogger.detachAppender(schemaWaiterLogs);
  }

  @Test
  void executeLogsInfoStartFinishAndErrorWithScriptName() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.execute(anyString())).thenReturn(false);
    when(statement.getUpdateCount()).thenReturn(-1);
    when(statement.getMoreResults()).thenReturn(false);

    DemoSqlScriptExecutor executor = new DemoSqlScriptExecutor(dataSource);
    String path = "fixtures/demo-discovery/01-first.sql";
    executor.execute(path);

    assertThat(messages(executorLogs, Level.INFO))
        .contains("SQL script start: " + path, "SQL script finish: " + path);

    doThrow(new SQLException("boom")).when(statement).execute(anyString());
    assertThatThrownBy(() -> executor.execute(path)).isInstanceOf(SQLException.class);

    ILoggingEvent error = last(executorLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("SQL script failed: " + path);
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void listLogsErrorWithDirectoryAndException() throws Exception {
    ResourcePatternResolver resolver = mock(ResourcePatternResolver.class);
    when(resolver.getResources(anyString())).thenThrow(new IOException("boom"));
    DemoSqlScriptScanner scanner = new DemoSqlScriptScanner(resolver);

    assertThatThrownBy(() -> scanner.list("fixtures/demo/"))
        .isInstanceOf(IllegalStateException.class);

    ILoggingEvent error = last(scannerLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("SQL fixture discovery failed under");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void listEmptyLogsErrorWithDirectoryAndException() {
    DemoSqlScriptScanner scanner =
        new DemoSqlScriptScanner(
            ResourcePatternUtils.getResourcePatternResolver(new DefaultResourceLoader()));

    assertThatThrownBy(() -> scanner.list("fixtures/demo-discovery/nested/missing/"))
        .isInstanceOf(IllegalStateException.class);

    ILoggingEvent error = last(scannerLogs, Level.ERROR);
    assertThat(error.getFormattedMessage())
        .contains("SQL fixture discovery found no scripts under");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void writeLogsErrorWithDemoSeedConfigNameAndException() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    PreparedStatement prepared = mock(PreparedStatement.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.prepareStatement(contains("INSERT INTO demo_seed_config")))
        .thenReturn(prepared);
    when(prepared.executeUpdate()).thenThrow(new SQLException("constraint"));

    assertThatThrownBy(() ->
            new DemoSeedParameterInserter(new NamedParameterJdbcTemplate(dataSource))
                .write(DemoSeedSettings.forLoad("ui", 1L, 2, 3, 4, 30, LocalDate.of(2026, 3, 9))))
        .isInstanceOf(RuntimeException.class);

    ILoggingEvent error = last(paramInserterLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("demo_seed_config insert failed");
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
    DemoSeedSchemaWaiter schemaWaiter = new DemoSeedSchemaWaiter(dataSource, Clock.systemUTC());

    assertThatThrownBy(() -> schemaWaiter.waitForProductSchema(Duration.ofMillis(10)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Timed out");

    ILoggingEvent error = last(schemaWaiterLogs, Level.ERROR);
    assertThat(error.getFormattedMessage()).contains("Schema wait timed out (github_owner");
    assertThat(error.getThrowableProxy()).isNotNull();
  }

  @Test
  void schemaWaitConnectionFailureLogsErrorWithGithubOwnerAndException() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    when(dataSource.getConnection()).thenThrow(new SQLException("down"));
    DemoSeedSchemaWaiter schemaWaiter = new DemoSeedSchemaWaiter(dataSource, Clock.systemUTC());

    assertThatThrownBy(() -> schemaWaiter.waitForProductSchema(Duration.ofSeconds(1)))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("down");

    ILoggingEvent error = last(schemaWaiterLogs, Level.ERROR);
    assertThat(error.getFormattedMessage())
        .contains("Schema wait failed to obtain connection (github_owner)");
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
