package com.kholodilin.repogrowth.support;

import com.kholodilin.demoseed.DemoSeedFactory;
import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import java.time.LocalDate;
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
      DemoSeedFactory.create(dataSource).loadUsersOnly(DemoSeedSettings.ui(LocalDate.now()));
      catalog.reload();
    };
  }
}
