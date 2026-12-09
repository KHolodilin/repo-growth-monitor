package com.kholodilin.repogrowth.support;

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
 * Ensures demo fixtures (including {@code demo_mock_login}) exist for mock-auth ITs via full {@code
 * fixtures/demo} catalog load.
 */
@TestConfiguration
public class DemoMockLoginBootstrap {

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  ApplicationRunner demoMockLoginSeed(DataSource dataSource, MockUserCatalog catalog) {
    return args -> {
      DemoSeedTestSupport.service(dataSource).load(DemoSeedSettings.ui(LocalDate.now()));
      catalog.reload();
    };
  }
}
