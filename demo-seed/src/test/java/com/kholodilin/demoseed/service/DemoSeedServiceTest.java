package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSeedTx;
import com.kholodilin.demoseed.repository.DemoSeedTxWork;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class DemoSeedServiceTest {

  @Test
  void loadRunsBootstrapInsertThenFixtures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    DemoSeedTx tx = mock(DemoSeedTx.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(catalog.listFixtureScripts()).thenReturn(List.of("00-a.sql", "10-b.sql"));
    doAnswer(
            inv -> {
              inv.getArgument(0, DemoSeedTxWork.class).execute(tx);
              return null;
            })
        .when(jdbc)
        .inTransaction(any());

    DemoSeedSettings settings =
        DemoSeedSettings.forLoad("generated", 42L, 5, 7, 11, 14, LocalDate.of(2026, 6, 1));
    new DemoSeedService(catalog, jdbc).load(settings);

    InOrder order = inOrder(catalog, tx);
    order.verify(catalog).listBootstrapScripts();
    order.verify(tx).executeBootstrapScript("00-config-schema.sql");
    order
        .verify(tx)
        .insertConfig(
            eq("generated"),
            eq(42L),
            eq(5),
            eq(7),
            eq(11),
            eq(14),
            eq(LocalDate.of(2026, 6, 1)));
    order.verify(catalog).listFixtureScripts();
    order.verify(tx).executeFixtureScript("00-a.sql");
    order.verify(tx).executeFixtureScript("10-b.sql");
  }

  @Test
  void loadPropagatesRepositoryFailures() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    doThrow(new SQLException("nope")).when(jdbc).inTransaction(any());

    assertThatThrownBy(() ->
            new DemoSeedService(catalog, jdbc).load(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
  }

  @Test
  void runWaitsLoadsAndCounts() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    DemoSeedTx tx = mock(DemoSeedTx.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(catalog.listFixtureScripts()).thenReturn(List.of());
    when(jdbc.count()).thenReturn(new DemoSeedJdbcRepository.SeedCounts(34L, 71L, 5L));
    doAnswer(
            inv -> {
              inv.getArgument(0, DemoSeedTxWork.class).execute(tx);
              return null;
            })
        .when(jdbc)
        .inTransaction(any());
    DemoSeedSettings settings =
        new DemoSeedSettings("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 12);

    new DemoSeedService(catalog, jdbc).run(settings);

    verify(jdbc).waitForProductSchema(Duration.ofSeconds(12));
    verify(jdbc).inTransaction(any());
    verify(jdbc).count();
  }

  @Test
  void runSkipsWaitWhenConfiguredZero() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    DemoSeedTx tx = mock(DemoSeedTx.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(catalog.listFixtureScripts()).thenReturn(List.of());
    when(jdbc.count()).thenReturn(new DemoSeedJdbcRepository.SeedCounts(1L, 1L, 1L));
    doAnswer(
            inv -> {
              inv.getArgument(0, DemoSeedTxWork.class).execute(tx);
              return null;
            })
        .when(jdbc)
        .inTransaction(any());

    new DemoSeedService(catalog, jdbc).run(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9)));

    verify(jdbc, never()).waitForProductSchema(any());
    verify(jdbc).inTransaction(any());
    verify(jdbc).count();
  }

  @Test
  void waitForProductSchemaDelegatesToJdbcRepository() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    Duration timeout = Duration.ofSeconds(3);

    new DemoSeedService(catalog, jdbc).waitForProductSchema(timeout);

    verify(jdbc).waitForProductSchema(timeout);
  }

  @Test
  void countDelegatesToJdbcRepository() throws Exception {
    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    when(jdbc.count()).thenReturn(new DemoSeedJdbcRepository.SeedCounts(34L, 71L, 5L));

    DemoSeedService.SeedCounts counts = new DemoSeedService(catalog, jdbc).count();

    assertThat(counts.owners()).isEqualTo(34L);
    assertThat(counts.repositories()).isEqualTo(71L);
    assertThat(counts.mockLogins()).isEqualTo(5L);
    verify(jdbc).count();
  }
}
