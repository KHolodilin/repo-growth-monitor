package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThat;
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
  void loadRunsBootstrapInsertThenFixtures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(catalog.listFixtureScripts()).thenReturn(List.of("00-a.sql", "10-b.sql"));

    DemoSeedSettings settings =
        DemoSeedSettings.forLoad("generated", 42L, 5, 7, 11, 14, LocalDate.of(2026, 6, 1));
    service(catalog, schema, scripts, config, counts).load(settings);

    InOrder order = inOrder(catalog, scripts, config);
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
  }

  @Test
  void loadPropagatesRepositoryFailures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    doThrow(new SQLException("nope")).when(scripts).executeBootstrapScript("00-config-schema.sql");

    assertThatThrownBy(() ->
            service(catalog, schema, scripts, config, counts)
                .load(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
  }

  @Test
  void runWaitsLoadsAndCounts() throws Exception {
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

    verify(schema).waitForProductSchema(Duration.ofSeconds(12));
    verify(scripts).executeBootstrapScript("00-config-schema.sql");
    verify(counts).count();
  }

  @Test
  void runSkipsWaitWhenConfiguredZero() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(catalog.listFixtureScripts()).thenReturn(List.of());
    when(counts.count()).thenReturn(new DemoSeedCountRepository.SeedCounts(1L, 1L, 1L));

    service(catalog, schema, scripts, config, counts)
        .run(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9)));

    verify(schema, never()).waitForProductSchema(org.mockito.ArgumentMatchers.any());
    verify(scripts).executeBootstrapScript("00-config-schema.sql");
    verify(counts).count();
  }

  @Test
  void waitForProductSchemaDelegatesToSchemaRepository() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    Duration timeout = Duration.ofSeconds(3);

    service(catalog, schema, scripts, config, counts).waitForProductSchema(timeout);

    verify(schema).waitForProductSchema(timeout);
  }

  @Test
  void countDelegatesToCountRepository() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedSchemaRepository schema = mock(DemoSeedSchemaRepository.class);
    DemoSqlScriptExecutor scripts = mock(DemoSqlScriptExecutor.class);
    DemoSeedConfigRepository config = mock(DemoSeedConfigRepository.class);
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(counts.count()).thenReturn(new DemoSeedCountRepository.SeedCounts(34L, 71L, 5L));

    DemoSeedService.SeedCounts counted =
        service(catalog, schema, scripts, config, counts).count();

    assertThat(counted.owners()).isEqualTo(34L);
    assertThat(counted.repositories()).isEqualTo(71L);
    assertThat(counted.mockLogins()).isEqualTo(5L);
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
