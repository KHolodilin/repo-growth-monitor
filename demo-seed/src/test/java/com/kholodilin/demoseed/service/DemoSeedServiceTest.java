package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSeedTx;
import com.kholodilin.demoseed.repository.DemoSeedTxWork;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import java.sql.SQLException;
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
    DemoSeedTx tx = mock(DemoSeedTx.class);
    when(scripts.listSqlScripts())
        .thenReturn(List.of("00-config-schema.sql", "00-a.sql", "10-b.sql"));
    doAnswer(
            inv -> {
              inv.getArgument(0, DemoSeedTxWork.class).execute(tx);
              return null;
            })
        .when(jdbc)
        .inTransaction(any());

    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));
    new DemoSeedService(scripts, jdbc).load(settings);

    InOrder order = inOrder(tx, scripts);
    order.verify(tx).executeScript("00-config-schema.sql");
    order.verify(tx).insertConfig(any());
    order.verify(scripts).listSqlScripts();
    order.verify(tx).executeScript("00-a.sql");
    order.verify(tx).executeScript("10-b.sql");
    verify(tx, times(1)).executeScript("00-config-schema.sql");
  }

  @Test
  void loadPropagatesRepositoryFailures() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    doThrow(new SQLException("nope")).when(jdbc).inTransaction(any());

    assertThatThrownBy(() ->
            new DemoSeedService(scripts, jdbc)
                .load(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
  }

  @Test
  void loadUsersOnlyRunsSchemaInsertAndUsersScript() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    DemoSeedTx tx = mock(DemoSeedTx.class);
    doAnswer(
            inv -> {
              inv.getArgument(0, DemoSeedTxWork.class).execute(tx);
              return null;
            })
        .when(jdbc)
        .inTransaction(any());
    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));

    new DemoSeedService(scripts, jdbc).loadUsersOnly(settings);

    InOrder order = inOrder(tx);
    order.verify(tx).executeScript("00-config-schema.sql");
    order.verify(tx).insertConfig(any());
    order.verify(tx).executeScript("05-users.sql");
  }

  @Test
  void runWaitsLoadsAndCounts() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    DemoSeedTx tx = mock(DemoSeedTx.class);
    when(scripts.listSqlScripts()).thenReturn(List.of("00-config-schema.sql"));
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

    new DemoSeedService(scripts, jdbc).run(settings);

    verify(jdbc).waitForProductSchema(Duration.ofSeconds(12));
    verify(jdbc).inTransaction(any());
    verify(jdbc).count();
  }

  @Test
  void runSkipsWaitWhenConfiguredZero() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    DemoSeedTx tx = mock(DemoSeedTx.class);
    when(scripts.listSqlScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(jdbc.count()).thenReturn(new DemoSeedJdbcRepository.SeedCounts(1L, 1L, 1L));
    doAnswer(
            inv -> {
              inv.getArgument(0, DemoSeedTxWork.class).execute(tx);
              return null;
            })
        .when(jdbc)
        .inTransaction(any());

    new DemoSeedService(scripts, jdbc).run(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9)));

    verify(jdbc, never()).waitForProductSchema(any());
    verify(jdbc).inTransaction(any());
    verify(jdbc).count();
  }

  @Test
  void waitForProductSchemaDelegatesToJdbcRepository() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    Duration timeout = Duration.ofSeconds(3);

    new DemoSeedService(scripts, jdbc).waitForProductSchema(timeout);

    verify(jdbc).waitForProductSchema(timeout);
  }

  @Test
  void countDelegatesToJdbcRepository() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    when(jdbc.count()).thenReturn(new DemoSeedJdbcRepository.SeedCounts(34L, 71L, 5L));

    DemoSeedService.SeedCounts counts = new DemoSeedService(scripts, jdbc).count();

    assertThat(counts.owners()).isEqualTo(34L);
    assertThat(counts.repositories()).isEqualTo(71L);
    assertThat(counts.mockLogins()).isEqualTo(5L);
    verify(jdbc).count();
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
  void loadUsersOnlyPropagatesFailures() throws Exception {
    DemoSqlScriptRepository scripts = mock(DemoSqlScriptRepository.class);
    DemoSeedJdbcRepository jdbc = mock(DemoSeedJdbcRepository.class);
    doThrow(new SQLException("x")).when(jdbc).inTransaction(any());

    assertThatThrownBy(() ->
            new DemoSeedService(scripts, jdbc)
                .loadUsersOnly(DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))))
        .isInstanceOf(SQLException.class);
    verify(jdbc).inTransaction(any());
  }
}
