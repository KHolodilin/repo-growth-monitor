package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.sql.Connection;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Wires repository-owned {@link DataSource}/{@link Connection} into {@link DemoSeedService}.
 *
 * <p>Keeps {@code java.sql}/{@code javax.sql} out of the service package.
 */
public final class DemoSeedFactory {

  private DemoSeedFactory() {}

  public static DemoSeedService create(DataSource dataSource) {
    return create(dataSource, new DemoSeedProperties());
  }

  public static DemoSeedService create(DataSource dataSource, DemoSeedProperties properties) {
    Objects.requireNonNull(dataSource, "dataSource");
    Objects.requireNonNull(properties, "properties");
    DemoSqlScriptRepository scripts =
        new DemoSqlScriptRepository(properties.normalizedFixturesDir());
    DemoSeedJdbcRepository jdbc = new DemoSeedJdbcRepository(dataSource, scripts);
    return new DemoSeedService(scripts, jdbc);
  }

  public static DemoSeedService create(Connection connection) {
    return create(connection, new DemoSeedProperties());
  }

  public static DemoSeedService create(Connection connection, DemoSeedProperties properties) {
    Objects.requireNonNull(connection, "connection");
    return create(new SingleConnectionDataSource(connection, true), properties);
  }
}
