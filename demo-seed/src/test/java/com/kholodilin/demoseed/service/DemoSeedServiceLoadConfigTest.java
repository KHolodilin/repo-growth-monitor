package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedConfigRepository;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSeedTransactions;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * Asserts bootstrap → insertConfig → fixtures fills {@code demo_seed_config} from settings via
 * {@code NamedParameterJdbcTemplate}.
 */
class DemoSeedServiceLoadConfigTest {

  @Test
  void loadInsertsDemoSeedConfigFromSettingsAfterBootstrapBeforeFixtures() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement scriptStatement = mock(Statement.class);
    PreparedStatement insert = mock(PreparedStatement.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.getAutoCommit()).thenReturn(true);
    when(connection.createStatement()).thenReturn(scriptStatement);
    when(scriptStatement.execute(anyString())).thenReturn(false);
    when(scriptStatement.getUpdateCount()).thenReturn(-1);
    when(scriptStatement.getMoreResults()).thenReturn(false);
    when(connection.prepareStatement(contains("INSERT INTO demo_seed_config"))).thenReturn(insert);
    when(insert.executeUpdate()).thenReturn(1);

    DemoSqlScriptCatalog catalog = mock(DemoSqlScriptCatalog.class);
    when(catalog.listBootstrapScripts()).thenReturn(List.of("00-config-schema.sql"));
    when(catalog.listFixtureScripts()).thenReturn(List.of("05-users.sql"));
    DemoSqlScriptExecutor executor =
        new DemoSqlScriptExecutor("fixtures/bootstrap/", "fixtures/demo/");
    DemoSeedConfigRepository config = new DemoSeedConfigRepository();
    DemoSeedService service =
        new DemoSeedService(
            catalog,
            new DemoSeedSchemaRepository(dataSource),
            new DemoSeedTransactions(dataSource, executor, config),
            new DemoSeedCountRepository(dataSource));

    LocalDate baseDate = LocalDate.of(2026, 6, 1);
    DemoSeedSettings settings =
        DemoSeedSettings.forLoad("generated", 42L, 5, 7, 11, 14, baseDate);

    service.load(settings);

    InOrder order = inOrder(connection, insert);
    order.verify(connection).createStatement();
    order.verify(connection).prepareStatement(contains("INSERT INTO demo_seed_config"));
    order.verify(insert).setString(1, "generated");
    order.verify(insert).setObject(eq(2), eq(42L));
    order.verify(insert).setObject(eq(3), eq(5));
    order.verify(insert).setObject(eq(4), eq(7));
    order.verify(insert).setObject(eq(5), eq(11));
    order.verify(insert).setObject(eq(6), eq(14));
    order.verify(insert).setObject(eq(7), eq(baseDate));
    order.verify(insert).executeUpdate();
    order.verify(connection).createStatement();
    order.verify(connection).commit();

    verify(catalog).listBootstrapScripts();
    verify(catalog).listFixtureScripts();
    assertThat(settings.preset()).isEqualTo("generated");
    assertThat(settings.seed()).isEqualTo(42L);
    assertThat(settings.userCount()).isEqualTo(5);
    assertThat(settings.ownerCount()).isEqualTo(7);
    assertThat(settings.repositoryCount()).isEqualTo(11);
    assertThat(settings.historyDays()).isEqualTo(14);
    assertThat(settings.baseDate()).isEqualTo(baseDate);
  }
}
