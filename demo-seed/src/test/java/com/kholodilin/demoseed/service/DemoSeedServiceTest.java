package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.model.SeedCounts;
import com.kholodilin.demoseed.repository.DemoSeedParameterInserter;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaWaiter;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import com.kholodilin.demoseed.repository.DemoSqlScriptScanner;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class DemoSeedServiceTest {

  @Test
  void runAppliesBootstrapInsertThenFixturesThenCounts() throws Exception {
    DemoSeedProperties properties = properties(
        "generated", 42L, 5, 7, 11, 14, LocalDate.of(2026, 6, 1), 0);
    DemoSqlScriptScanner scanner = mock(DemoSqlScriptScanner.class);
    DemoSeedSchemaWaiter schemaWaiter = mock(DemoSeedSchemaWaiter.class);
    DemoSqlScriptExecutor executor = mock(DemoSqlScriptExecutor.class);
    DemoSeedParameterInserter paramInserter = mock(DemoSeedParameterInserter.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    String bootstrapDir = properties.getBootstrapDir();
    String fixturesDir = properties.getFixturesDir();
    when(scanner.list(bootstrapDir))
        .thenReturn(List.of(bootstrapDir + "00-config-schema.sql"));
    when(scanner.list(fixturesDir))
        .thenReturn(List.of(fixturesDir + "00-a.sql", fixturesDir + "10-b.sql"));
    when(counts.count()).thenReturn(new SeedCounts(1L, 2L, 3L));

    service(properties, scanner, schemaWaiter, executor, paramInserter, counts).run();

    InOrder order = inOrder(scanner, executor, paramInserter, counts);
    order.verify(scanner).list(bootstrapDir);
    order.verify(executor).execute(bootstrapDir + "00-config-schema.sql");
    order.verify(paramInserter).insert(properties.toSettings());
    order.verify(scanner).list(fixturesDir);
    order.verify(executor).execute(fixturesDir + "00-a.sql");
    order.verify(executor).execute(fixturesDir + "10-b.sql");
    order.verify(counts).count();
    verify(schemaWaiter, never()).waitForProductSchema(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void runWaitsBeforeFixturesWhenConfigured() throws Exception {
    DemoSeedProperties properties =
        properties("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 12);
    DemoSqlScriptScanner scanner = mock(DemoSqlScriptScanner.class);
    DemoSeedSchemaWaiter schemaWaiter = mock(DemoSeedSchemaWaiter.class);
    DemoSqlScriptExecutor executor = mock(DemoSqlScriptExecutor.class);
    DemoSeedParameterInserter paramInserter = mock(DemoSeedParameterInserter.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    String bootstrapDir = properties.getBootstrapDir();
    when(scanner.list(bootstrapDir))
        .thenReturn(List.of(bootstrapDir + "00-config-schema.sql"));
    when(scanner.list(properties.getFixturesDir())).thenReturn(List.of());
    when(counts.count()).thenReturn(new SeedCounts(34L, 71L, 5L));

    service(properties, scanner, schemaWaiter, executor, paramInserter, counts).run();

    InOrder order = inOrder(schemaWaiter, executor, counts);
    order.verify(schemaWaiter).waitForProductSchema(Duration.ofSeconds(12));
    order.verify(executor).execute(bootstrapDir + "00-config-schema.sql");
    order.verify(counts).count();
  }

  @Test
  void runRethrowsSchemaWaitFailures() throws Exception {
    DemoSeedProperties properties =
        properties("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 5);
    DemoSqlScriptScanner scanner = mock(DemoSqlScriptScanner.class);
    DemoSeedSchemaWaiter schemaWaiter = mock(DemoSeedSchemaWaiter.class);
    DemoSqlScriptExecutor executor = mock(DemoSqlScriptExecutor.class);
    DemoSeedParameterInserter paramInserter = mock(DemoSeedParameterInserter.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    doThrow(new SQLException("no schema"))
        .when(schemaWaiter)
        .waitForProductSchema(Duration.ofSeconds(5));

    assertThatThrownBy(
            () -> service(properties, scanner, schemaWaiter, executor, paramInserter, counts).run())
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("no schema");
    verify(executor, never()).execute(org.mockito.ArgumentMatchers.anyString());
  }

  @Test
  void runRethrowsScriptFailures() throws Exception {
    DemoSeedProperties properties =
        properties("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 0);
    DemoSqlScriptScanner scanner = mock(DemoSqlScriptScanner.class);
    DemoSeedSchemaWaiter schemaWaiter = mock(DemoSeedSchemaWaiter.class);
    DemoSqlScriptExecutor executor = mock(DemoSqlScriptExecutor.class);
    DemoSeedParameterInserter paramInserter = mock(DemoSeedParameterInserter.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    String bootstrapDir = properties.getBootstrapDir();
    String path = bootstrapDir + "00-config-schema.sql";
    when(scanner.list(bootstrapDir)).thenReturn(List.of(path));
    doThrow(new SQLException("nope")).when(executor).execute(path);

    assertThatThrownBy(
            () -> service(properties, scanner, schemaWaiter, executor, paramInserter, counts).run())
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("nope");
    verify(counts, never()).count();
  }

  @Test
  void runRethrowsInsertConfigFailures() throws Exception {
    DemoSeedProperties properties =
        properties("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 0);
    DemoSqlScriptScanner scanner = mock(DemoSqlScriptScanner.class);
    DemoSeedSchemaWaiter schemaWaiter = mock(DemoSeedSchemaWaiter.class);
    DemoSqlScriptExecutor executor = mock(DemoSqlScriptExecutor.class);
    DemoSeedParameterInserter paramInserter = mock(DemoSeedParameterInserter.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(scanner.list(properties.getBootstrapDir()))
        .thenReturn(List.of(properties.getBootstrapDir() + "00-config-schema.sql"));
    doThrow(new IllegalStateException("constraint"))
        .when(paramInserter)
        .insert(properties.toSettings());

    assertThatThrownBy(
            () -> service(properties, scanner, schemaWaiter, executor, paramInserter, counts).run())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("constraint");
    verify(counts, never()).count();
  }

  @Test
  void runRethrowsFixtureScriptFailures() throws Exception {
    DemoSeedProperties properties =
        properties("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 0);
    DemoSqlScriptScanner scanner = mock(DemoSqlScriptScanner.class);
    DemoSeedSchemaWaiter schemaWaiter = mock(DemoSeedSchemaWaiter.class);
    DemoSqlScriptExecutor executor = mock(DemoSqlScriptExecutor.class);
    DemoSeedParameterInserter paramInserter = mock(DemoSeedParameterInserter.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    String fixturesDir = properties.getFixturesDir();
    String path = fixturesDir + "05-users.sql";
    when(scanner.list(properties.getBootstrapDir())).thenReturn(List.of());
    when(scanner.list(fixturesDir)).thenReturn(List.of(path));
    doThrow(new SQLException("fixture boom")).when(executor).execute(path);

    assertThatThrownBy(
            () -> service(properties, scanner, schemaWaiter, executor, paramInserter, counts).run())
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("fixture boom");
    verify(counts, never()).count();
  }

  @Test
  void runRethrowsCountFailures() throws Exception {
    DemoSeedProperties properties =
        properties("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 0);
    DemoSqlScriptScanner scanner = mock(DemoSqlScriptScanner.class);
    DemoSeedSchemaWaiter schemaWaiter = mock(DemoSeedSchemaWaiter.class);
    DemoSqlScriptExecutor executor = mock(DemoSqlScriptExecutor.class);
    DemoSeedParameterInserter paramInserter = mock(DemoSeedParameterInserter.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(scanner.list(properties.getBootstrapDir())).thenReturn(List.of());
    when(scanner.list(properties.getFixturesDir())).thenReturn(List.of());
    when(counts.count()).thenThrow(new SQLException("count boom"));

    assertThatThrownBy(
            () -> service(properties, scanner, schemaWaiter, executor, paramInserter, counts).run())
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("count boom");
  }

  private static DemoSeedProperties properties(
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate,
      int schemaWaitSeconds) {
    DemoSeedProperties properties = new DemoSeedProperties();
    properties.setPreset(preset);
    properties.setSeed(seed);
    properties.setUserCount(userCount);
    properties.setOwnerCount(ownerCount);
    properties.setRepositoryCount(repositoryCount);
    properties.setHistoryDays(historyDays);
    properties.setBaseDate(baseDate);
    properties.setSchemaWaitSeconds(schemaWaitSeconds);
    return properties;
  }

  private static DemoSeedService service(
      DemoSeedProperties properties,
      DemoSqlScriptScanner scanner,
      DemoSeedSchemaWaiter schemaWaiter,
      DemoSqlScriptExecutor executor,
      DemoSeedParameterInserter paramInserter,
      DemoSeedCountRepository counts) {
    return new DemoSeedService(properties, scanner, schemaWaiter, executor, paramInserter, counts);
  }
}
