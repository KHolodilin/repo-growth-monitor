package com.kholodilin.repogrowth.support;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.repository.DemoSeedConfigRepository;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.sql.Connection;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Test helper: builds demo-seed service/repos with Spring {@code @Transactional} proxies on script
 * executor and config insert. Call {@link DemoSeedService#run} (schema wait is skipped when
 * settings use {@code schemaWaitSeconds=0}).
 */
public final class DemoSeedTestSupport {

  private DemoSeedTestSupport() {}

  public static DemoSeedService service(DataSource dataSource) {
    return service(dataSource, new DemoSeedProperties());
  }

  public static DemoSeedService service(DataSource dataSource, DemoSeedProperties properties) {
    Objects.requireNonNull(dataSource, "dataSource");
    Objects.requireNonNull(properties, "properties");
    String bootstrapDir = properties.normalizedBootstrapDir();
    String fixturesDir = properties.normalizedFixturesDir();
    DemoSqlScriptCatalog catalog = new DemoSqlScriptCatalog(bootstrapDir, fixturesDir);
    DemoSqlScriptExecutor executor =
        transactional(
            new DemoSqlScriptExecutor(dataSource, bootstrapDir, fixturesDir), dataSource);
    DemoSeedConfigRepository config =
        transactional(new DemoSeedConfigRepository(dataSource), dataSource);
    return new DemoSeedService(
        catalog,
        new DemoSeedSchemaRepository(dataSource),
        executor,
        config,
        new DemoSeedCountRepository(dataSource));
  }

  public static DemoSeedService service(Connection connection) {
    Objects.requireNonNull(connection, "connection");
    return service(new SingleConnectionDataSource(connection, true));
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
