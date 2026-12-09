package com.kholodilin.repogrowth.support;

import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import java.sql.Connection;
import java.sql.Statement;
import javax.sql.DataSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * Ensures {@code demo_mock_login} exists for mock-auth ITs that do not run the full demo SQL seed.
 */
@TestConfiguration
public class DemoMockLoginBootstrap {

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  ApplicationRunner demoMockLoginSeed(DataSource dataSource, MockUserCatalog catalog) {
    return args -> {
      try (Connection connection = dataSource.getConnection();
          Statement st = connection.createStatement()) {
        st.execute(
            """
            CREATE TABLE IF NOT EXISTS demo_seed_config (
              preset text NOT NULL,
              seed bigint NOT NULL,
              user_count int,
              owner_count int,
              repository_count int,
              history_days int NOT NULL,
              base_date date NOT NULL
            )
            """);
        st.execute("DELETE FROM demo_seed_config");
        st.execute(
            """
            INSERT INTO demo_seed_config (
              preset, seed, user_count, owner_count, repository_count, history_days, base_date
            ) VALUES ('ui', 1, NULL, NULL, NULL, 30, CURRENT_DATE)
            """);
        DemoSqlFixtureLoader.executeScript(
            connection,
            DemoSqlFixtureLoader.readClasspath(DemoSqlFixtureLoader.CLASSPATH_DIR + "05-users.sql"),
            "05-users.sql");
      }
      catalog.reload();
    };
  }
}
