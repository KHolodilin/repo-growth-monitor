package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedConfigRepository;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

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
    when(counts.count()).thenReturn(new DemoSeedCountRepository.SeedCounts(1L, 2L, 3L));

    DemoSeedSettings settings =
        DemoSeedSettings.forLoad("generated", 42L, 5, 7, 11, 14, LocalDate.of(2026, 6, 1));
    service(catalog, schema, scripts, config, counts).run(settings);

    InOrder order = inOrder(catalog, scripts, config, counts);
    order.verify(catalog).listBootstrapScripts();
    order.verify(scripts).executeBootstrapScript("00-config-schema.sql");
    order
        .verify(config)
        .insertConfig(
            eq("generated"),
            eq(42L),
            eq(5),
            eq(7),
            eq(11),
            eq(14),
            eq(LocalDate.of(2026, 6, 1)));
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
    when(counts.count()).thenReturn(new DemoSeedCountRepository.SeedCounts(34L, 71L, 5L));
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
    doThrow(new IllegalStateException("constraint"))
        .when(config)
        .insertConfig(
            eq("ui"),
            eq(1L),
            eq(null),
            eq(null),
            eq(null),
            eq(30),
            eq(LocalDate.of(2026, 3, 9)));

    assertThatThrownBy(
            () ->
                service(catalog, schema, scripts, config, counts)
                    .run(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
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

  @Test
  void objectProviderConstructorDelegatesToSelfSupplier() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of());
    when(catalog.listFixtureScripts()).thenReturn(List.of());
    when(counts.count()).thenReturn(new DemoSeedCountRepository.SeedCounts(1L, 1L, 1L));

    AtomicReference<DemoSeedService> self = new AtomicReference<>();
    @SuppressWarnings("unchecked")
    org.springframework.beans.factory.ObjectProvider<DemoSeedService> provider =
        mock(org.springframework.beans.factory.ObjectProvider.class);
    when(provider.getObject()).thenAnswer(invocation -> self.get());
    DemoSeedService service =
        new DemoSeedService(catalog, schema, scripts, config, counts, provider);
    self.set(service);

    service.run(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9)));
    verify(counts).count();
  }

  private static DemoSeedService service(
      DemoSqlScriptCatalog catalog,
      DemoSeedSchemaRepository schema,
      DemoSqlScriptExecutor scripts,
      DemoSeedConfigRepository config,
      DemoSeedCountRepository counts) {
    AtomicReference<DemoSeedService> self = new AtomicReference<>();
    DemoSeedService service = new DemoSeedService(catalog, schema, scripts, config, counts, self::get);
    self.set(service);
    return service;
  }
}
