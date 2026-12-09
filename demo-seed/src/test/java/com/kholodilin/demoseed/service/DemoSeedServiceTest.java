package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.demoseed.model.SeedCounts;
import com.kholodilin.demoseed.repository.DemoSeedConfigRepository;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

class DemoSeedServiceTest {

  @Test
  void runAppliesBootstrapInsertThenFixturesThenCounts() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(catalog.listFixtureScripts()).thenReturn(List.of("00-a.sql", "10-b.sql"));
    when(counts.count()).thenReturn(new SeedCounts(1L, 2L, 3L));

    DemoSeedSettings settings =
        DemoSeedSettings.forLoad("generated", 42L, 5, 7, 11, 14, LocalDate.of(2026, 6, 1));
    service(catalog, schema, scripts, config, counts).run(settings);

    InOrder order = inOrder(catalog, scripts, config, counts);
    order.verify(catalog).listBootstrapScripts();
    order.verify(scripts).executeBootstrapScript("00-config-schema.sql");
    order.verify(config).insertConfig(settings);
    order.verify(catalog).listFixtureScripts();
    order.verify(scripts).executeFixtureScript("00-a.sql");
    order.verify(scripts).executeFixtureScript("10-b.sql");
    order.verify(counts).count();
    verify(schema, never()).waitForProductSchema(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void runWaitsBeforeFixturesWhenConfigured() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(catalog.listFixtureScripts()).thenReturn(List.of());
    when(counts.count()).thenReturn(new SeedCounts(34L, 71L, 5L));
    DemoSeedSettings settings =
        new DemoSeedSettings("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 12);

    service(catalog, schema, scripts, config, counts).run(settings);

    InOrder order = inOrder(schema, scripts, counts);
    order.verify(schema).waitForProductSchema(Duration.ofSeconds(12));
    order.verify(scripts).executeBootstrapScript("00-config-schema.sql");
    order.verify(counts).count();
  }

  @Test
  void runRethrowsSchemaWaitFailures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    doThrow(new SQLException("no schema"))
        .when(schema)
        .waitForProductSchema(Duration.ofSeconds(5));
    DemoSeedSettings settings =
        new DemoSeedSettings("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 5);

    assertThatThrownBy(() -> service(catalog, schema, scripts, config, counts).run(settings))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("no schema");
    verify(scripts, never()).executeBootstrapScript(org.mockito.ArgumentMatchers.anyString());
  }

  @Test
  void runRethrowsScriptFailures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    doThrow(new SQLException("nope")).when(scripts).executeBootstrapScript("00-config-schema.sql");

    assertThatThrownBy(
            () ->
                service(catalog, schema, scripts, config, counts)
                    .run(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("nope");
    verify(counts, never()).count();
  }

  @Test
  void runRethrowsInsertConfigFailures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));
    doThrow(new IllegalStateException("constraint")).when(config).insertConfig(settings);

    assertThatThrownBy(() -> service(catalog, schema, scripts, config, counts).run(settings))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("constraint");
    verify(counts, never()).count();
  }

  @Test
  void runRethrowsFixtureScriptFailures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of());
    when(catalog.listFixtureScripts()).thenReturn(List.of("05-users.sql"));
    doThrow(new SQLException("fixture boom")).when(scripts).executeFixtureScript("05-users.sql");

    assertThatThrownBy(
            () ->
                service(catalog, schema, scripts, config, counts)
                    .run(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("fixture boom");
    verify(counts, never()).count();
  }

  @Test
  void runRethrowsCountFailures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of());
    when(catalog.listFixtureScripts()).thenReturn(List.of());
    when(counts.count()).thenThrow(new SQLException("count boom"));

    assertThatThrownBy(
            () ->
                service(catalog, schema, scripts, config, counts)
                    .run(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("count boom");
  }

  private static DemoSeedService service(
      DemoSqlScriptCatalog catalog,
      DemoSeedSchemaRepository schema,
      DemoSqlScriptExecutor scripts,
      DemoSeedConfigRepository config,
      DemoSeedCountRepository counts) {
    return new DemoSeedService(catalog, schema, scripts, config, counts, passthroughTxManager());
  }

  /** Runs callbacks immediately without a real DataSource (unit tests). */
  private static PlatformTransactionManager passthroughTxManager() {
    return new PlatformTransactionManager() {
      @Override
      public TransactionStatus getTransaction(TransactionDefinition definition) {
        return new SimpleTransactionStatus();
      }

      @Override
      public void commit(TransactionStatus status) {}

      @Override
      public void rollback(TransactionStatus status) {}
    };
  }
}
