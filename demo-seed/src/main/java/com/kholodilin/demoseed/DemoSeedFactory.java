package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedFixturesConfig;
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
    Objects.requireNonNull(dataSource, "dataSource");
    DemoSqlScriptRepository scripts =
        new DemoSqlScriptRepository(DemoSeedFixturesConfig.fixturesDir());
    DemoSeedJdbcRepository jdbc = new DemoSeedJdbcRepository(dataSource, scripts);
    return new DemoSeedService(scripts, jdbc);
  }

  public static DemoSeedService create(Connection connection) {
    Objects.requireNonNull(connection, "connection");
    return create(new SingleConnectionDataSource(connection, true));
  }
}
