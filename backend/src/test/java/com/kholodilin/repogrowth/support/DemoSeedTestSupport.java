package com.kholodilin.repogrowth.support;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedParameterInserter;
import com.kholodilin.demoseed.repository.DemoSeedSchemaWaiter;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import com.kholodilin.demoseed.repository.DemoSqlScriptScanner;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.sql.Connection;
import java.time.Clock;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Test helper: builds {@link DemoSeedService} with classpath scanner, schema waiter, TX-proxied
 * executor, parameter inserter, and count repository.
 */
public final class DemoSeedTestSupport {

  private DemoSeedTestSupport() {}

  public static DemoSeedService service(DataSource dataSource) {
    DemoSeedProperties properties = new DemoSeedProperties();
    properties.setSchemaWaitSeconds(0);
    return service(dataSource, properties);
  }

  public static DemoSeedService service(DataSource dataSource, DemoSeedSettings settings) {
    Objects.requireNonNull(settings, "settings");
    return service(dataSource, propertiesFrom(settings));
  }

  public static DemoSeedService service(DataSource dataSource, DemoSeedProperties properties) {
    Objects.requireNonNull(dataSource, "dataSource");
    Objects.requireNonNull(properties, "properties");
    DemoSqlScriptScanner scanner =
        new DemoSqlScriptScanner(new PathMatchingResourcePatternResolver());
    DemoSqlScriptExecutor executor =
        transactional(new DemoSqlScriptExecutor(dataSource), dataSource);
    NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(dataSource);
    return new DemoSeedService(
        properties,
        scanner,
        new DemoSeedSchemaWaiter(dataSource, Clock.systemUTC()),
        executor,
        new DemoSeedParameterInserter(named),
        new DemoSeedCountRepository(dataSource));
  }

  public static DemoSeedService service(Connection connection) {
    Objects.requireNonNull(connection, "connection");
    return service(new SingleConnectionDataSource(connection, true));
  }

  public static DemoSeedService service(Connection connection, DemoSeedSettings settings) {
    Objects.requireNonNull(connection, "connection");
    return service(new SingleConnectionDataSource(connection, true), settings);
  }

  static DemoSeedProperties propertiesFrom(DemoSeedSettings settings) {
    DemoSeedProperties properties = new DemoSeedProperties();
    properties.setPreset(settings.preset());
    properties.setSeed(settings.seed());
    properties.setUserCount(settings.userCount());
    properties.setOwnerCount(settings.ownerCount());
    properties.setRepositoryCount(settings.repositoryCount());
    properties.setHistoryDays(settings.historyDays());
    properties.setBaseDate(settings.baseDate());
    properties.setSchemaWaitSeconds(settings.schemaWaitSeconds());
    return properties;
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
