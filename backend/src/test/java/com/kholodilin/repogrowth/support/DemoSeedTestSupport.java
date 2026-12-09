package com.kholodilin.repogrowth.support;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.sql.Connection;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** Test helper: builds demo-seed service/repos directly (no production Factory). */
public final class DemoSeedTestSupport {

  private DemoSeedTestSupport() {}

  public static DemoSeedService service(DataSource dataSource) {
    return service(dataSource, new DemoSeedProperties());
  }

  public static DemoSeedService service(DataSource dataSource, DemoSeedProperties properties) {
    Objects.requireNonNull(dataSource, "dataSource");
    Objects.requireNonNull(properties, "properties");
    DemoSqlScriptRepository scripts =
        new DemoSqlScriptRepository(properties.normalizedFixturesDir());
    return new DemoSeedService(scripts, new DemoSeedJdbcRepository(dataSource, scripts));
  }

  public static DemoSeedService service(Connection connection) {
    Objects.requireNonNull(connection, "connection");
    return service(new SingleConnectionDataSource(connection, true));
  }
}
