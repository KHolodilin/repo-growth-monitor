package com.kholodilin.demoseed.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.demoseed.model.SeedCounts;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedParameterInserter;
import com.kholodilin.demoseed.repository.DemoSeedSchemaWaiter;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import com.kholodilin.demoseed.repository.DemoSqlScriptScanner;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Asserts bootstrap → {@link com.kholodilin.demoseed.repository.DemoSeedParameterInserter#write} →
 * fixtures fills {@code demo_seed_config} from properties. {@link
 * com.kholodilin.demoseed.repository.DemoSqlScriptExecutor} is {@code @Transactional}; {@code
 * write} is not.
 */
class DemoSeedServiceWriteConfigTest {

  @Test
  void runWritesDemoSeedConfigFromPropertiesAfterBootstrapBeforeFixtures() throws Exception {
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

    LocalDate baseDate = LocalDate.of(2026, 6, 1);
    DemoSeedProperties properties = new DemoSeedProperties();
    properties.setPreset("generated");
    properties.setSeed(42L);
    properties.setUserCount(5);
    properties.setOwnerCount(7);
    properties.setRepositoryCount(11);
    properties.setHistoryDays(14);
    properties.setBaseDate(baseDate);
    properties.setSchemaWaitSeconds(0);

    String bootstrapDir = properties.getBootstrapDir();
    String fixturesDir = properties.getFixturesDir();
    DemoSqlScriptScanner scanner = mock(DemoSqlScriptScanner.class);
    when(scanner.list(bootstrapDir)).thenReturn(List.of(bootstrapDir + "00-config-schema.sql"));
    when(scanner.list(fixturesDir)).thenReturn(List.of(fixturesDir + "05-users.sql"));
    DemoSeedCountRepository counts = mock(DemoSeedCountRepository.class);
    when(counts.count()).thenReturn(new SeedCounts(1L, 1L, 1L));

    DemoSeedService service = transactionalService(dataSource, properties, scanner, counts);

    service.run();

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

    verify(scanner).list(bootstrapDir);
    verify(scanner).list(fixturesDir);
    verify(counts).count();
    DemoSeedSettings settings = properties.toSettings();
    assertThat(settings.preset()).isEqualTo("generated");
    assertThat(settings.seed()).isEqualTo(42L);
    assertThat(settings.userCount()).isEqualTo(5);
    assertThat(settings.ownerCount()).isEqualTo(7);
    assertThat(settings.repositoryCount()).isEqualTo(11);
    assertThat(settings.historyDays()).isEqualTo(14);
    assertThat(settings.baseDate()).isEqualTo(baseDate);
  }

  private static DemoSeedService transactionalService(
      DataSource dataSource,
      DemoSeedProperties properties,
      DemoSqlScriptScanner scanner,
      DemoSeedCountRepository counts) {
    DemoSqlScriptExecutor executor =
        transactional(new DemoSqlScriptExecutor(dataSource), dataSource);
    return new DemoSeedService(
        properties,
        scanner,
        new DemoSeedSchemaWaiter(dataSource, Clock.systemUTC()),
        executor,
        new DemoSeedParameterInserter(new NamedParameterJdbcTemplate(dataSource)),
        counts);
  }

  @SuppressWarnings("unchecked")
  private static <T> T transactional(T target, DataSource dataSource) {
    DataSourceTransactionManager txManager = new DataSourceTransactionManager(dataSource);
    TransactionInterceptor interceptor =
        new TransactionInterceptor(txManager, new AnnotationTransactionAttributeSource());
    ProxyFactory factory = new ProxyFactory(target);
    factory.setProxyTargetClass(true);
    factory.addAdvice(interceptor);
    return (T) factory.getProxy();
  }
}
